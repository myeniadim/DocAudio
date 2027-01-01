package com.msku.ceng.docaudio.playback;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import com.msku.ceng.docaudio.R;
import com.msku.ceng.docaudio.data.Store;
import com.msku.ceng.docaudio.util.Languages;
import com.msku.ceng.docaudio.util.ReaderLauncher;
import com.msku.ceng.docaudio.util.ReadingSpeed;
import com.msku.ceng.docaudio.util.ReadingVoice;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Reads a document aloud, also when the reader is closed or the screen is off. The reader binds to it to
 * show and control the reading; the notification, the lock screen and headset buttons control it through
 * a media session. Everything here runs on the main thread.
 */
public class ReadingService extends Service {

    /** What the reader wants to know while it is open. */
    public interface Listener {
        void onSentenceChanged(int index);

        void onPlayingChanged(boolean playing);

        void onFinished();

        void onVoiceMissing(Locale language);

        void onSpeechFailed(Locale language);
    }

    public class LocalBinder extends Binder {
        public ReadingService getService() {
            return ReadingService.this;
        }
    }

    private static final String TAG = "ReadingService";
    private static final String CHANNEL = "reading";
    private static final int NOTIFICATION_ID = 1;
    private static final String ACTION_PLAY = "com.msku.ceng.docaudio.PLAY";
    private static final String ACTION_PAUSE = "com.msku.ceng.docaudio.PAUSE";
    private static final String ACTION_PREVIOUS = "com.msku.ceng.docaudio.PREVIOUS";
    private static final String ACTION_NEXT = "com.msku.ceng.docaudio.NEXT";
    private static final String ACTION_CLOSE = "com.msku.ceng.docaudio.CLOSE";

    // How long a paused reading stays in the notification.
    private static final long PAUSED_TIMEOUT_MS = 10 * 60 * 1000;
    private static final long SAVE_EVERY_MS = 60 * 1000;
    // Longer than any single sentence takes; renewed with every sentence.
    private static final long WAKE_LOCK_MS = 5 * 60 * 1000;

    // How long an online voice may take to make its first sound before the phone's default voice takes over.
    private static final long ONLINE_TIMEOUT_MS = 6 * 1000;

    private static ReadingService running;

    private final IBinder binder = new LocalBinder();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable leaveLater = this::leaveForeground;
    private final Runnable onlineTimeout = this::leaveOnlineVoice;

    private TextToSpeech tts;
    private boolean connected = false;
    private boolean connectFailed = false;
    // True once the engine speaks the reading language.
    private boolean voiceReady = false;
    private Locale language;
    // The chosen online voice could not be reached; the default one reads until the user presses play again.
    private boolean onlineFailed = false;

    private String docKey = "";
    private String title = "";
    private List<String> sentences = Collections.emptyList();
    private int index = 0;
    /** When the position was last saved, on the clock of {@link SystemClock#elapsedRealtime()}. */
    private long savedAt;
    private boolean playing = false;
    private int utteranceCount = 0;
    private String utteranceId = "";
    // Where the speech started in the sentence, and the word being spoken now or when it was paused.
    private int spokenFrom = 0;
    private int wordStart = 0;
    // Not every engine tells which word it is speaking.
    private boolean wordsReported = false;

    private Listener listener;
    private MediaSession session;
    private AudioManager audioManager;
    private AudioFocusRequest focusRequest;
    private AudioAttributes speech;
    private final SilentTrack silentTrack = new SilentTrack();
    // Another app took the sound for a moment (a call, a voice message); go on afterwards.
    private boolean resumeOnFocus = false;
    private PowerManager.WakeLock wakeLock;
    private boolean inForeground = false;

    private final BroadcastReceiver headphonesUnplugged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            pause();
        }
    };
    private boolean receiverRegistered = false;

    /** Stops the reading of a document that is being removed from the library. */
    public static void close(String docKey) {
        if (running != null && running.isOpen(docKey)) running.closeDocument();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;

        NotificationChannel channel = new NotificationChannel(CHANNEL, getString(R.string.reading_channel),
                NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);

        speech = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build();
        audioManager = getSystemService(AudioManager.class);
        focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(speech)
                // Speech under another sound is hard to follow, so pause instead of getting quieter.
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(this::onFocusChanged, handler)
                .build();
        wakeLock = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DocAudio:reading");
        wakeLock.setReferenceCounted(false);

        session = new MediaSession(this, TAG);
        session.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                play();
            }

            @Override
            public void onPause() {
                pause();
            }

            @Override
            public void onStop() {
                pause();
                leaveForeground();
            }

            @Override
            public void onSkipToNext() {
                next();
            }

            @Override
            public void onSkipToPrevious() {
                previous();
            }
        }, handler);

        tts = new TextToSpeech(this, status -> handler.post(() -> onEngineReady(status)));
        tts.setAudioAttributes(speech);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String id) { }

            @Override
            public void onAudioAvailable(String id, byte[] audio) {
                handler.post(() -> onSoundStarted(id));
            }

            @Override
            public void onDone(String id) {
                handler.post(() -> onSentenceDone(id));
            }

            @Override
            public void onRangeStart(String id, int start, int end, int frame) {
                handler.post(() -> onWordStarted(id, start));
            }

            @Override
            public void onError(String id) {
                onError(id, TextToSpeech.ERROR);
            }

            @Override
            public void onError(String id, int errorCode) {
                handler.post(() -> onSentenceFailed(id, errorCode));
            }
        });
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_PLAY.equals(action)) play();
        else if (ACTION_PAUSE.equals(action)) pause();
        else if (ACTION_PREVIOUS.equals(action)) previous();
        else if (ACTION_NEXT.equals(action)) next();
        else if (ACTION_CLOSE.equals(action)) {
            pause();
            leaveForeground();
        }
        return START_NOT_STICKY;
    }

    // Swiping the app away from the recent apps ends the reading too, as in other players.
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        pause();
        leaveForeground();
    }

    @Override
    public void onDestroy() {
        pause();
        handler.removeCallbacksAndMessages(null);
        running = null;
        tts.shutdown();
        session.release();
        super.onDestroy();
    }

    // ---- Used by the reader ----

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    /** The reader is gone. Reading goes on; a paused one ends. */
    public void onReaderClosed(Listener closed) {
        if (listener != closed) return;
        listener = null;
        if (!playing) leaveForeground();
    }

    public boolean isOpen(String docKey) {
        return !sentences.isEmpty() && this.docKey.equals(docKey);
    }

    public boolean isPlaying() {
        return playing;
    }

    public int getIndex() {
        return index;
    }

    /** Takes over a document without starting to read. Another document that is being read stops. */
    public void open(String docKey, String title, List<String> sentences, int index) {
        if (!isOpen(docKey)) {
            pause();
            leaveForeground();
            language = null;
            voiceReady = false;
        }
        this.docKey = docKey;
        this.title = title;
        this.sentences = sentences;
        this.index = index;
        wordStart = 0;
    }

    public void setLanguage(Locale language) {
        if (language.equals(this.language) && voiceReady) return;
        this.language = language;
        applyLanguage();
        if (playing) speak();
    }

    /**
     * The user has chosen another speed. The voice cannot change it while speaking, so it stops and goes on
     * from the same word. If the engine does not report words, the speed changes with the next sentence.
     */
    public void onSpeedChanged() {
        if (playing && wordsReported) speakFrom(wordStart);
        updateSession();
    }

    /** The speed was changed outside the reader, while a book may be read in the background. */
    public static void speedChanged() {
        if (running != null) running.onSpeedChanged();
    }

    /** The same for the voice. */
    public static void voiceChanged() {
        if (running != null && running.language != null) running.onVoiceChanged();
    }

    /** The user has chosen another voice. Like a new speed, it goes on from the same word. */
    public void onVoiceChanged() {
        onlineFailed = false;
        applyLanguage();
        boolean goOn = playing && wordsReported;
        // The new voice has to show for itself that it reports words.
        wordsReported = false;
        if (goOn) speakFrom(wordStart);
    }

    /** The languages the phone has a voice for. Empty until the engine is ready. */
    public List<Locale> availableLanguages() {
        List<Locale> voices = new ArrayList<>();
        if (!connected) return voices;
        for (Locale candidate : Languages.all()) {
            if (tts.isLanguageAvailable(candidate) >= TextToSpeech.LANG_AVAILABLE) voices.add(candidate);
        }
        return voices;
    }

    // ---- Controls ----

    public void play() {
        if (playing || sentences.isEmpty()) return;
        if (connectFailed) {
            if (listener != null) listener.onSpeechFailed(languageForMessage());
            return;
        }
        if (audioManager.requestAudioFocus(focusRequest) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        playing = true;
        resumeOnFocus = false;
        if (onlineFailed) {
            onlineFailed = false;
            applyLanguage();
        }
        handler.removeCallbacks(leaveLater);
        if (!receiverRegistered) {
            ContextCompat.registerReceiver(this, headphonesUnplugged,
                    new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED);
            receiverRegistered = true;
        }
        enterForeground();
        silentTrack.start(speech);
        if (listener != null) listener.onPlayingChanged(true);
        // Before the engine is ready this only remembers the wish; see onEngineReady and setLanguage.
        speakFrom(wordStart);
    }

    public void pause() {
        resumeOnFocus = false;
        audioManager.abandonAudioFocusRequest(focusRequest);
        stopSpeaking();
    }

    public void next() {
        if (index < sentences.size() - 1) seekTo(index + 1);
    }

    public void previous() {
        if (index > 0) seekTo(index - 1);
    }

    /** Moves to a sentence. Goes on reading from there if it was reading. */
    public void seekTo(int target) {
        if (target < 0 || target >= sentences.size()) return;
        index = target;
        wordStart = 0;
        if (listener != null) listener.onSentenceChanged(index);
        if (!playing || SystemClock.elapsedRealtime() - savedAt >= SAVE_EVERY_MS) saveProgress();
        if (playing) speak();
        updateSession();
    }

    private void stopSpeaking() {
        if (!playing) return;
        playing = false;
        utteranceId = "";
        handler.removeCallbacks(onlineTimeout);
        tts.stop();
        silentTrack.stop();
        if (wakeLock.isHeld()) wakeLock.release();
        if (receiverRegistered) {
            unregisterReceiver(headphonesUnplugged);
            receiverRegistered = false;
        }
        saveProgress();
        updateSession();
        handler.removeCallbacks(leaveLater);
        handler.postDelayed(leaveLater, PAUSED_TIMEOUT_MS);
        if (listener != null) listener.onPlayingChanged(false);
    }

    /** Stops whatever is being read, because the user signs out. */
    public static void closeAny() {
        if (running != null) running.closeDocument();
    }

    private void closeDocument() {
        pause();
        leaveForeground();
        sentences = Collections.emptyList();
        docKey = "";
    }

    private void onFocusChanged(int change) {
        if (change == AudioManager.AUDIOFOCUS_GAIN) {
            if (resumeOnFocus) play();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS) {
            pause();
        } else if (playing) {
            stopSpeaking();
            resumeOnFocus = true;
        }
    }

    // ---- Speech ----

    private void onEngineReady(int status) {
        connected = status == TextToSpeech.SUCCESS;
        connectFailed = !connected;
        if (connected) {
            applyLanguage();
            if (playing) speak();
        } else if (playing) {
            pause();
            if (listener != null) listener.onSpeechFailed(languageForMessage());
        }
    }

    private void applyLanguage() {
        voiceReady = connected && language != null
                && ReadingVoice.apply(tts, language,
                        onlineFailed ? ReadingVoice.DEFAULT : ReadingVoice.get(this, language));
    }

    /** Goes on from the same word with the default voice. Returns false if no online voice was in use. */
    private boolean leaveOnlineVoice() {
        if (!playing || onlineFailed || !ReadingVoice.isOnline(tts)) return false;
        Log.w(TAG, "Online voice not reachable, using the default voice");
        onlineFailed = true;
        applyLanguage();
        speakFrom(wordStart);
        return true;
    }

    private void speak() {
        speakFrom(0);
    }

    // Reads the current sentence from a character on.
    private void speakFrom(int start) {
        if (!connected || language == null) return;
        // The voice may have been installed since the last try.
        if (!voiceReady) applyLanguage();
        if (!voiceReady) {
            pause();
            if (listener != null) listener.onVoiceMissing(language);
            return;
        }
        wakeLock.acquire(WAKE_LOCK_MS);
        tts.setSpeechRate(ReadingSpeed.get(this) / 100f);
        utteranceId = "SENTENCE_" + ++utteranceCount;
        spokenFrom = start;
        wordStart = start;
        handler.removeCallbacks(onlineTimeout);
        if (!onlineFailed && ReadingVoice.isOnline(tts)) handler.postDelayed(onlineTimeout, ONLINE_TIMEOUT_MS);
        if (tts.speak(sentences.get(index).substring(start), TextToSpeech.QUEUE_FLUSH, null, utteranceId) != TextToSpeech.SUCCESS) {
            onSentenceFailed(utteranceId, TextToSpeech.ERROR);
        }
    }

    private void onSoundStarted(String id) {
        if (id.equals(utteranceId)) handler.removeCallbacks(onlineTimeout);
    }

    private void onWordStarted(String id, int start) {
        if (!id.equals(utteranceId)) return;
        wordsReported = true;
        wordStart = spokenFrom + start;
    }

    private void onSentenceDone(String id) {
        // Late events of a sentence that was stopped or skipped are ignored.
        if (!playing || !id.equals(utteranceId)) return;
        handler.removeCallbacks(onlineTimeout);
        if (index + 1 < sentences.size()) {
            seekTo(index + 1);
            return;
        }
        index = 0;
        wordStart = 0;
        pause();
        Store.get(this).setFinished(docKey);
        leaveForeground();
        if (listener != null) listener.onFinished();
    }

    private void onSentenceFailed(String id, int errorCode) {
        if (!playing || !id.equals(utteranceId)) return;
        Log.e(TAG, "TTS error " + errorCode);
        if (leaveOnlineVoice()) return;
        pause();
        if (listener != null) listener.onSpeechFailed(languageForMessage());
    }

    private Locale languageForMessage() {
        return language != null ? language : Languages.forNotes(this);
    }

    // Every pause and every jump while paused is saved. While reading, once in a while is enough: each time is a write to the cloud, and
    // only the last minute is lost if the system ends the app.
    private void saveProgress() {
        if (sentences.isEmpty()) return;
        savedAt = SystemClock.elapsedRealtime();
        Store.get(this).saveProgress(docKey, index, sentences.size());
    }

    // ---- Notification and media session ----

    private void enterForeground() {
        // Started as well as bound, so it stays when the reader closes. The user has just pressed play in the
        // reader, or the service still is in the foreground, so starting is allowed.
        if (!inForeground) startService(new Intent(this, ReadingService.class));
        inForeground = true;
        session.setActive(true);
        updateSession();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIFICATION_ID, buildNotification());
        }
    }

    private void leaveForeground() {
        handler.removeCallbacks(leaveLater);
        resumeOnFocus = false;
        if (!inForeground) return;
        inForeground = false;
        session.setActive(false);
        stopForeground(true);
        stopSelf();
    }

    private void updateSession() {
        if (!inForeground) return;
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, statusText())
                .build());
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SKIP_TO_NEXT
                        | PlaybackState.ACTION_STOP)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                        playing ? ReadingSpeed.get(this) / 100f : 0)
                .build());
        getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, buildNotification());
    }

    private String statusText() {
        return getString(R.string.reader_status_sentence, index + 1, sentences.size());
    }

    private Notification buildNotification() {
        Intent reader = ReaderLauncher.forDocument(this, docKey)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openReader = PendingIntent.getActivity(this, 0, reader,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_nav_library)
                .setContentTitle(title)
                .setContentText(statusText())
                .setContentIntent(openReader)
                .setDeleteIntent(command(ACTION_CLOSE))
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setOngoing(playing)
                .addAction(action(R.drawable.ic_previous, R.string.reader_previous, ACTION_PREVIOUS))
                .addAction(playing ? action(R.drawable.ic_pause, R.string.reader_pause, ACTION_PAUSE)
                        : action(R.drawable.ic_play, R.string.reader_play, ACTION_PLAY))
                .addAction(action(R.drawable.ic_next, R.string.reader_next, ACTION_NEXT))
                .setStyle(new Notification.MediaStyle()
                        .setMediaSession(session.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2))
                .build();
    }

    private Notification.Action action(int icon, int label, String action) {
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), getString(label), command(action))
                .build();
    }

    private PendingIntent command(String action) {
        return PendingIntent.getService(this, 0, new Intent(this, ReadingService.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE);
    }
}

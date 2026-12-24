package com.msku.ceng.docaudio.playback;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

/**
 * Plays silence in a loop. Android sends headset buttons to the app that plays sound, but the speech is
 * played by the text-to-speech engine, which is another app. With this the buttons reach our session.
 */
class SilentTrack {

    private static final int SAMPLE_RATE = 8000;

    private AudioTrack track;

    void start(AudioAttributes attributes) {
        if (track != null) return;
        short[] silence = new short[SAMPLE_RATE];
        AudioTrack created = new AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(new AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(silence.length * 2)
                .build();
        created.write(silence, 0, silence.length);
        created.setLoopPoints(0, silence.length, -1);
        created.play();
        track = created;
    }

    void stop() {
        if (track == null) return;
        track.release();
        track = null;
    }
}

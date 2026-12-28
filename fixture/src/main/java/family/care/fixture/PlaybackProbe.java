package family.care.fixture;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.util.Log;

/** Silent playback for testing a player that keeps running after its activity is hidden. */
final class PlaybackProbe {
    private final MediaSession session;
    private final AudioTrack track;

    PlaybackProbe(Context context) {
        session = new MediaSession(context, "CarePlaybackProbe");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPause() {
                Log.i("CarePlayback", "pause received");
                track.pause();
                session.setActive(false);
            }
            @Override public void onPlay() { Log.e("CarePlayback", "unexpected play"); }
        });
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PAUSE)
                .setState(PlaybackState.STATE_PLAYING, 0, 1f).build());
        session.setActive(true);
        byte[] silence = new byte[16000];
        track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA).build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(8000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(silence.length).build();
        track.write(silence, 0, silence.length);
        track.setLoopPoints(0, silence.length / 2, -1);
        track.play();
        Log.i("CarePlayback", "silent playback started");
    }

    void close() {
        session.release();
        track.release();
        Log.i("CarePlayback", "released");
    }
}

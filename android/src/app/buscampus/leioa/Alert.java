package app.buscampus.leioa;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;


final class Alert {
    private static final AudioAttributes VOICE = new AudioAttributes.Builder().setUsage(12).setContentType(1).build();
    private final AudioManager am;
    private final Context c;
    private AudioFocusRequest focus;
    private MediaPlayer mp;
    private int raised;
    private int restore = -1;
    private final Vibrator vib;

    Alert(Context context) {
        this.c = context;
        this.am = (AudioManager) context.getSystemService(AudioManager.class);
        this.vib = (Vibrator) context.getSystemService(Vibrator.class);
    }

    void say(int i, boolean z) {
        quiet();
        if (z) {
            this.vib.vibrate(VibrationEffect.createWaveform(new long[]{0, 500, 200, 500, 200, 800}, -1), new AudioAttributes.Builder().setUsage(4).build());
        }
        AudioFocusRequest build = new AudioFocusRequest.Builder(3).setAudioAttributes(VOICE).build();
        this.focus = build;
        this.am.requestAudioFocus(build);
        int streamVolume = this.am.getStreamVolume(3);
        int round = Math.round(this.am.getStreamMaxVolume(3) / 3.0f);
        if (streamVolume < round) {
            try {
                this.am.setStreamVolume(3, round, 0);
                this.restore = streamVolume;
                this.raised = round;
            } catch (SecurityException unused) {
            }
        }
        try {
            MediaPlayer create = MediaPlayer.create(this.c, i, VOICE, this.am.generateAudioSessionId());
            this.mp = create;
            create.setWakeMode(this.c, 1);
            this.mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override // android.media.MediaPlayer.OnCompletionListener
                public final void onCompletion(MediaPlayer mediaPlayer) {
                    Alert.this.lambda$say$0(mediaPlayer);
                }
            });
            this.mp.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override // android.media.MediaPlayer.OnErrorListener
                public final boolean onError(MediaPlayer mediaPlayer, int i2, int i3) {
                    boolean lambda$say$1;
                    lambda$say$1 = Alert.this.lambda$say$1(mediaPlayer, i2, i3);
                    return lambda$say$1;
                }
            });
            this.mp.start();
            Log.i("Llegada", "voz " + this.c.getResources().getResourceEntryName(i));
        } catch (RuntimeException e) {
            Log.e("Llegada", "voz", e);
            quiet();
        }
    }

    
    public /* synthetic */ void lambda$say$0(MediaPlayer mediaPlayer) {
        quiet();
    }

    
    public /* synthetic */ boolean lambda$say$1(MediaPlayer mediaPlayer, int i, int i2) {
        quiet();
        return true;
    }

    void stop() {
        this.vib.cancel();
        quiet();
    }

    private void quiet() {
        MediaPlayer mediaPlayer = this.mp;
        if (mediaPlayer != null) {
            mediaPlayer.release();
            this.mp = null;
        }
        AudioFocusRequest audioFocusRequest = this.focus;
        if (audioFocusRequest != null) {
            this.am.abandonAudioFocusRequest(audioFocusRequest);
            this.focus = null;
        }
        if (this.restore >= 0 && this.am.getStreamVolume(3) == this.raised) {
            try {
                this.am.setStreamVolume(3, this.restore, 0);
            } catch (SecurityException unused) {
            }
        }
        this.restore = -1;
    }
}

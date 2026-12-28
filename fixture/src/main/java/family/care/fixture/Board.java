package family.care.fixture;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.TextView;

/** Independent touch receiver for the simulator build. No account or network required. */
public final class Board extends Activity {
    private TextView panel;
    private int page = 1, stray, down, cancelled;
    private float x, y;
    private PlaybackProbe playback;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        panel = new TextView(this);
        panel.setGravity(Gravity.CENTER);
        panel.setTextColor(0xffffffff);
        panel.setTextSize(24);
        setContentView(panel);
        render();
        if (getIntent().getBooleanExtra("playback", false)) {
            playback = new PlaybackProbe(this);
            panel.postDelayed(this::stopPlayback, 20000);
        }
        if (getIntent().getBooleanExtra("transition", false)) {
            panel.setText("模拟其他应用的临时启动窗口");
            panel.postDelayed(this::finish, 1800);
            return;
        }
        if (getIntent().getBooleanExtra("dialog", false)) {
            new AlertDialog.Builder(this)
                    .setTitle("测试弹窗")
                    .setMessage("防误触开启后，点击和滑动均不应操作此弹窗。")
                    .setPositiveButton("确认", (dialog, which) -> Log.i("CareFixture", "dialog clicked"))
                    .setOnCancelListener(dialog -> Log.i("CareFixture", "dialog cancelled"))
                    .show();
        }
    }

    private void stopPlayback() {
        if (playback != null) playback.close();
        playback = null;
    }

    @Override protected void onDestroy() {
        stopPlayback();
        super.onDestroy();
    }

    private void render() {
        String count = "page=" + page + " stray=" + stray + " down=" + down + " cancel=" + cancelled;
        panel.setBackgroundColor(page % 2 == 0 ? 0xff463857 : 0xff183e44);
        panel.setText("手势测试板\n\n第 " + page + " 页\n\n误触 " + stray + " 次\n收到 " + down + " 次按下\n取消 " + cancelled + " 次");
        Log.i("CareFixture", count);
    }

    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x = e.getX(); y = e.getY(); down++; render(); break;
            case MotionEvent.ACTION_POINTER_DOWN:
                stray++; render(); break;
            case MotionEvent.ACTION_CANCEL:
                cancelled++; render(); break;
            case MotionEvent.ACTION_UP:
                float dy = e.getY() - y;
                if (Math.abs(dy) < panel.getHeight() / 5f || Math.abs(dy) < Math.abs(e.getX() - x)) stray++;
                else page += dy < 0 ? 1 : -1;
                render(); break;
            default: break;
        }
        return true;
    }
}

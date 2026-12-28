package family.care.callfixture;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Offline navigation test. No telephone, microphone, camera, network or chat SDK. */
public class CallBoard extends Activity {
    private String scenario;
    private LinearLayout content;
    private String contact;
    private boolean ignored;
    private AudioManager simulatedAudio;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        scenario = getIntent().getStringExtra("scenario");
        directory("already".equals(scenario));
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        endAudio();
        if (intent.hasExtra("scenario")) scenario = intent.getStringExtra("scenario");
        ignored = false;
        directory("already".equals(scenario));
        // Cover the first few accessibility polls with a window from another package.
        if ("transition".equals(scenario)) {
            startActivity(new Intent().setClassName("family.care.fixture", "family.care.fixture.Board")
                    .putExtra("transition", true));
        }
    }

    private void endAudio() {
        if (simulatedAudio == null) return;
        simulatedAudio.setMode(AudioManager.MODE_NORMAL);
        simulatedAudio = null;
    }

    @Override protected void onStop() {
        endAudio();
        super.onStop();
    }

    private void page(String title) {
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(36, 168, 36, 150);
        setContentView(content);
        label("本机通话测试板  ·  " + title);
        Log.i("CareCalls", "state=" + title);
    }

    private TextView label(String text) {
        TextView v = new TextView(this);
        v.setGravity(Gravity.CENTER);
        v.setTextSize(21f);
        v.setPadding(0, 24, 0, 24);
        v.setText(text);
        content.addView(v);
        return v;
    }

    private Button button(String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        return b;
    }

    private void directory(boolean open) {
        page(open ? "directory" : "start");
        if (open) {
            if ("unstarred".equals(scenario)) {
                // Also usable for local OCR tests. The exact name is outside the starred section.
                label("通讯录");
                label("星标朋友").setGravity(Gravity.START);
                label("N").setGravity(Gravity.START);
            } else label("星标朋友");
            content.addView(button("NuanTest", () -> profile("NuanTest")));
            content.addView(button("NuanTestOther", () -> profile("NuanTestOther")));
            if ("duplicate".equals(scenario)) content.addView(button("NuanTest", () -> profile("other")));
        }
        content.addView(new TextView(this), new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout bar = new LinearLayout(this);
        for (String name : new String[] {"微信", "通讯录", "发现", "我"}) {
            // Custom controls may only expose the caption through the accessibility node.
            Button item = new Button(this) {
                @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(info);
                    if ("labels".equals(scenario)) {
                        info.setText(null);
                        info.setContentDescription(name + " 选项卡");
                    }
                    if ("touch".equals(scenario)) {
                        info.setClickable(false);
                        info.removeAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK);
                    }
                }
            };
            item.setText(name);
            item.setOnClickListener(v -> {
                if ("retry".equals(scenario) && !ignored) {
                    ignored = true;
                    Log.i("CareCalls", "state=ignored");
                } else if ("already".equals(scenario)) {
                    page("ERROR");
                } else directory(name.equals("通讯录"));
            });
            item.setSelected(open && name.equals("通讯录"));
            bar.addView(item, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        content.addView(bar);
    }

    private void profile(String name) {
        contact = name;
        page("profile");
        content.addView(button("返回", () -> directory(true)));
        label("wrong".equals(scenario) ? "someone else" : name);
        if ("labels".equals(scenario)) {
            LinearLayout row = new LinearLayout(this);
            for (String value : new String[]{"微信号：", "test_acct"}) {
                TextView part = new TextView(this);
                part.setText(value);
                row.addView(part);
            }
            content.addView(row);
        } else label("微信号：test_acct");
        content.addView(button("发消息", () -> page("ERROR")));
        content.addView(button("音视频通话", () -> {
            Log.i("CareCalls", "state=choice");
            String[] options = "missing".equals(scenario) ? new String[]{"视频通话"} :
                    new String[]{"视频通话", "语音通话"};
            new AlertDialog.Builder(this).setItems(options, (dialog, index) -> {
                page(index == 0 ? "video" : "voice");
                label(contact);
                label("这里只记录选择，不会拨号");
                if ("hangup".equals(scenario) && Build.PRODUCT.startsWith("sdk")) {
                    AudioManager audio = getSystemService(AudioManager.class);
                    if (audio.getMode() != AudioManager.MODE_NORMAL) return;
                    simulatedAudio = audio;
                    audio.setMode(AudioManager.MODE_IN_COMMUNICATION);
                    content.postDelayed(() -> {
                        if (simulatedAudio != null) {
                            endAudio();
                            page("ended");
                        }
                    }, 3400);
                }
            }).show();
        }));
    }
}

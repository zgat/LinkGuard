// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package local.linkguard.app;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** A single visible confirmation activity. No network, storage, service or link replay. */
public final class Confirm extends Activity {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final IBinder.DeathRecipient death = () -> main.post(() -> decide(false));
    private IBinder reply;
    private boolean done, night;
    private long deadline, enabledAt;
    private int fg, sub, accent;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setFinishOnTouchOutside(true);
        Bundle args = getIntent().getExtras();
        if (args == null || state != null || locked()) { finish(); return; }
        reply = args.getBinder("reply");
        deadline = args.getLong("until");
        long remaining = deadline - SystemClock.elapsedRealtime();
        String from = args.getString("from"), dest = args.getString("to"), pkg = args.getString("pkg");
        if (reply == null || remaining < 850 || remaining > 20000 || !valid(from) || !valid(dest)
                || !valid(pkg)) { finish(); return; }
        from=displayName(args.getString("sourcePkg"),from);
        dest=displayName(pkg,dest);
        try { reply.linkToDeath(death,0); } catch (RemoteException e) { finish(); return; }
        night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        fg = night ? 0xfff3f6f9 : 0xff16222c;
        sub = night ? 0xffc4cdd6 : 0xff465766;
        accent = night ? 0xff80dbcb : 0xff006758;
        ScrollView scroll = new ScrollView(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(22),dp(21),dp(22),dp(18));
        scroll.addView(panel);
        scroll.setBackground(round(night ? 0xff20282c : 0xfff9fbfb,24));
        getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        text(panel,getString(R.string.blocked_header),13,accent,0);
        text(panel,getString(R.string.open_question,dest),22,fg,10);
        text(panel,getString(R.string.foreground) + from,15,fg,14);
        text(panel,getString(R.string.package_name) + pkg,13,sub,4);
        text(panel,getString(R.string.allow_hint_once),14,sub,12);
        LinearLayout row = new LinearLayout(this);
        LinearLayout.LayoutParams fill = new LinearLayout.LayoutParams(-1,-2);
        fill.topMargin = dp(18);
        panel.addView(row,fill);
        button(row,getString(R.string.keep_blocking),false);
        Button allow = button(row,getString(R.string.allow_once),true);
        allow.setEnabled(false);
        allow.setAlpha(.48f);
        setContentView(scroll);
        int width = getWindowManager().getCurrentWindowMetrics().getBounds().width();
        getWindow().setLayout(Math.min(dp(378),width - dp(32)),WindowManager.LayoutParams.WRAP_CONTENT);
        enabledAt = SystemClock.elapsedRealtime()+650;
        send(3);
        main.postDelayed(() -> { if (!done) { allow.setEnabled(true); allow.setAlpha(1); } },650);
        main.postDelayed(() -> decide(false),remaining);
    }
    private String displayName(String pkg,String fallback) {
        if (getPackageName().equals(pkg)) return getString(R.string.app_name);
        if (guard.Rules.STOCK.equals(pkg)) return getString(R.string.browser);
        if (guard.Rules.JD.equals(pkg)) return getString(R.string.jd);
        if (guard.Rules.THUNDER.equals(pkg)) return getString(R.string.thunder);
        return fallback;
    }
    private static boolean valid(String v) { return v != null && !v.isEmpty() && v.length() <= 256; }
    private boolean locked() { return getSystemService(KeyguardManager.class).isKeyguardLocked(); }
    private void decide(boolean allow) {
        if (done) return;
        long now = SystemClock.elapsedRealtime();
        if (allow && (now < enabledAt || !hasWindowFocus())) return;
        done = true;
        main.removeCallbacksAndMessages(null);
        send(allow && now < deadline && !locked() ? 2 : 1);
        finish();
    }
    private void send(int code) {
        if (reply != null) {
            Parcel data = Parcel.obtain();
            try {
                data.writeInterfaceToken("local.linkguard.app.Decision");
                reply.transact(code, data, null, IBinder.FLAG_ONEWAY);
            } catch (RemoteException ignored) {
                // The user service has already stopped.
            } finally { data.recycle(); }
        }
    }
    @Override protected void onStop() {
        decide(false);
        super.onStop();
    }
    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        if (reply != null) try { reply.unlinkToDeath(death,0); } catch (RuntimeException ignored) {}
        super.onDestroy();
    }
    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private GradientDrawable round(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }
    private void text(LinearLayout parent,String content,int size,int color,int padding) {
        TextView v = new TextView(this);
        v.setTextSize(size);
        v.setTextColor(color);
        v.setText(content);
        v.setPadding(0,dp(padding),0,0);
        parent.addView(v,new LinearLayout.LayoutParams(-1,-2));
    }
    private Button button(LinearLayout target,String label,boolean permit) {
        Button b = new Button(this,null,0);
        b.setText(label);
        b.setTextSize(15);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(permit ? (night ? 0xff0d302c : 0xffffffff) : fg);
        b.setBackground(round(permit ? accent : (night ? 0xff364248 : 0xffe4eaec),18));
        b.setPadding(dp(4),dp(10),dp(4),dp(10));
        b.setFilterTouchesWhenObscured(true);
        b.setOnClickListener(v -> decide(permit));
        b.setMinHeight(dp(48));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,-2,1);
        if (permit) params.leftMargin = dp(10);
        target.addView(b,params);
        return b;
    }
}

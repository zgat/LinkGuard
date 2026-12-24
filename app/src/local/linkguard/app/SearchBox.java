// SPDX-License-Identifier: LicenseRef-LinkGuard-Noncommercial-NoClaude-1.0
package local.linkguard.app;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import java.util.function.Consumer;

final class SearchBox extends LinearLayout {
    private final EditText field;
    SearchBox(Main host, String prompt, Consumer<String> changed) {
        super(host);
        setGravity(Gravity.CENTER_VERTICAL);
        setBackground(host.round(host.paper, 14));
        field = new EditText(host);
        field.setTextSize(15);
        field.setTextColor(host.ink);
        field.setHintTextColor(host.muted);
        field.setHint(prompt);
        field.setSingleLine(true);
        field.setMinHeight(host.dp(48));
        field.setPadding(host.dp(14), host.dp(7), host.dp(6), host.dp(7));
        field.setBackground(null);
        field.setSaveEnabled(false);
        field.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        addView(field, new LayoutParams(0, -2, 1f));
        Button clear = host.button(this, host.getString(R.string.clear), false, v -> setQuery(""));
        clear.setVisibility(GONE);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) {
                clear.setVisibility(s.length()==0 ? GONE : VISIBLE);
                changed.accept(s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }
    String query() { return field.getText().toString(); }
    void setQuery(String value) {
        field.setText(value);
        field.setSelection(value.length());
    }
}

package ink.satz.compare;

import android.app.Activity;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;

/** One chat-like text field. Records when its text last changed, so the runner can time the keyboard. */
public class Pad extends Activity {
    EditText field;
    volatile long changedAt; volatile int changes;
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(40, 160, 40, 40);
        field = new EditText(this);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        field.setImeOptions(EditorInfo.IME_ACTION_NONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN);
        field.setTextSize(20);
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { changedAt = SystemClock.uptimeMillis(); changes++; }
        });
        page.addView(field, -1, -2); setContentView(page); field.requestFocus();
    }
    /** Replace the field with the sentence context and let the keyboard read it afresh. */
    void reset(String text) {
        field.setText(text); field.setSelection(text.length()); field.requestFocus();
        InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        im.restartInput(field); im.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
    }
}

package lab.keyboard.fixture;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import java.nio.charset.StandardCharsets;
import android.util.Base64;

/** Dedicated offline test editor. Only public replay prompts should be supplied. */
public final class Editor extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        EditText field=new EditText(this);
        field.setSingleLine(false);
        field.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        field.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        String encoded=getIntent().getStringExtra("context64");
        if(encoded!=null)field.setText(new String(Base64.decode(encoded,Base64.DEFAULT),StandardCharsets.UTF_8));
        field.setSelection(field.length());
        setContentView(field);
        field.requestFocus();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        field.postDelayed(()->((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE)).showSoftInput(field,InputMethodManager.SHOW_IMPLICIT),200);
    }
}


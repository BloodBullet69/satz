package ink.satz.test;
import android.app.*;
import android.content.*;
import android.os.*;
import android.graphics.Color;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;

public class Fixture extends Activity {
    EditText editor;android.webkit.WebView web;volatile int action;
    boolean relativeOnly;
    /** G2-lite (E2EChecks): every edit of the keyboard reaches the field 40 ms late, reads answer at once (stale), like web apps that batch updates. */
    volatile boolean delayed;
    volatile String rawValue="";
    void legacy(){
        View terminal=new View(this){
            public boolean onCheckIsTextEditor(){return true;}
            public InputConnection onCreateInputConnection(EditorInfo e){
                e.inputType=android.text.InputType.TYPE_NULL;e.imeOptions=EditorInfo.IME_ACTION_NONE;
                return new BaseInputConnection(this,false){
                    public boolean sendKeyEvent(KeyEvent event){
                        if(event.getAction()==KeyEvent.ACTION_DOWN){
                            if(event.getKeyCode()==KeyEvent.KEYCODE_DEL&&!rawValue.isEmpty())rawValue=rawValue.substring(0,rawValue.length()-1);
                            else if(event.getUnicodeChar()>0)rawValue+=new String(Character.toChars(event.getUnicodeChar()));
                        }
                        return true;
                    }
                };
            }
        };
        terminal.setFocusableInTouchMode(true);setContentView(terminal);terminal.requestFocus();
        terminal.postDelayed(()->((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(terminal,InputMethodManager.SHOW_IMPLICIT),200);
    }
    void browser(){
        // JavaScript stays on: TypingTest reads the textarea with evaluateJavascript. The page is a fixed snippet; no content or file access (#137).
        web=new android.webkit.WebView(this);web.getSettings().setJavaScriptEnabled(true);web.getSettings().setAllowContentAccess(false);web.getSettings().setAllowFileAccess(false);setContentView(web);
        web.loadDataWithBaseURL(null,"<meta name='viewport' content='width=device-width, initial-scale=1'><textarea aria-label='Message' style='position:fixed;top:30%;left:5%;width:90%;height:100px;font-size:24px'></textarea>","text/html","UTF-8",null);
    }
    public void onCreate(Bundle b){
        super.onCreate(b);getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        if("address".equals(getIntent().getStringExtra("form"))){addressForm();return;}
        if("login".equals(getIntent().getStringExtra("form"))){loginForm();return;}
        LinearLayout page=new LinearLayout(this);page.setOrientation(1);page.setPadding(44,160,44,40);page.setBackgroundColor(0xff17191a);
        TextView title=new TextView(this);title.setText("Writing sample");title.setTextSize(24);title.setTextColor(Color.WHITE);page.addView(title);
        editor=new EditText(this){
            @Override public InputConnection onCreateInputConnection(EditorInfo info){
                InputConnection connection=super.onCreateInputConnection(info);
                if(delayed&&connection!=null)return late(connection);
                if(!relativeOnly||connection==null)return connection;
                return new InputConnectionWrapper(connection,false){
                    @Override public SurroundingText getSurroundingText(int before,int after,int flags){return null;}
                    @Override public ExtractedText getExtractedText(ExtractedTextRequest request,int flags){return null;}
                };
            }
        };
        editor.setId(0x410001);editor.setTextSize(21);editor.setMinLines(3);editor.setGravity(Gravity.TOP);page.addView(editor,-1,-2);setContentView(page);
        editor.setOnEditorActionListener((field,id,event)->{action=id;return id==EditorInfo.IME_ACTION_SEND;});
    }
    static InputConnection late(InputConnection target){
        Handler main=new Handler(Looper.getMainLooper());
        return new InputConnectionWrapper(target,false){
            boolean later(Runnable edit){main.postDelayed(edit,40);return true;}
            @Override public boolean beginBatchEdit(){return later(super::beginBatchEdit);}
            @Override public boolean endBatchEdit(){return later(super::endBatchEdit);}
            @Override public boolean commitText(CharSequence t,int p){return later(()->super.commitText(t,p));}
            @Override public boolean setComposingText(CharSequence t,int p){return later(()->super.setComposingText(t,p));}
            @Override public boolean setComposingRegion(int a,int b){return later(()->super.setComposingRegion(a,b));}
            @Override public boolean finishComposingText(){return later(super::finishComposingText);}
            @Override public boolean deleteSurroundingText(int a,int b){return later(()->super.deleteSurroundingText(a,b));}
            @Override public boolean deleteSurroundingTextInCodePoints(int a,int b){return later(()->super.deleteSurroundingTextInCodePoints(a,b));}
            @Override public boolean setSelection(int a,int b){return later(()->super.setSelection(a,b));}
            @Override public boolean commitCorrection(CorrectionInfo c){return later(()->super.commitCorrection(c));}
            @Override public boolean sendKeyEvent(KeyEvent e){return later(()->super.sendKeyEvent(e));}
        };
    }
    /** Address form with autofill hints for the inline chip check: name, street, postal code, city, e-mail, password. */
    void addressForm(){
        LinearLayout page=new LinearLayout(this);page.setOrientation(1);page.setPadding(44,120,44,40);page.setBackgroundColor(0xff17191a);
        String[][] rows={{"Name","name"},{"Street","postalAddressStreetAddress"},{"Postal code","postalCode"},{"City","postalAddressLocality"},{"E-mail","emailAddress"},{"Password","password"}};
        int[] types={android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME,android.text.InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS,0,
            android.text.InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS,android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD};
        for(int i=0;i<rows.length;i++){
            EditText f=new EditText(this);f.setHint(rows[i][0]);f.setContentDescription(rows[i][0]);f.setId(0x410100+i);f.setTextSize(18);f.setTextColor(Color.WHITE);f.setHintTextColor(Color.GRAY);
            f.setInputType(android.text.InputType.TYPE_CLASS_TEXT|types[i]);f.setAutofillHints(rows[i][1]);f.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_YES);
            page.addView(f,-1,-2);if(i==0)editor=f;
        }
        setContentView(page);editor.requestFocus();
    }
    /** Login form like a password manager fills it: username, then password. QaAutofill offers both, so Android continues the
     *  form in the password field without a new request (no Satz chips may show there). */
    void loginForm(){
        LinearLayout page=new LinearLayout(this);page.setOrientation(1);page.setPadding(44,120,44,40);page.setBackgroundColor(0xff17191a);
        String[][] rows={{"Username","username"},{"Password","password"}};
        int[] types={0,android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD};
        for(int i=0;i<rows.length;i++){
            EditText f=new EditText(this);f.setHint(rows[i][0]);f.setContentDescription(rows[i][0]);f.setId(0x410200+i);f.setTextSize(18);f.setTextColor(Color.WHITE);f.setHintTextColor(Color.GRAY);
            f.setInputType(android.text.InputType.TYPE_CLASS_TEXT|types[i]);f.setAutofillHints(rows[i][1]);f.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_YES);
            page.addView(f,-1,-2);if(i==0)editor=f;
        }
        setContentView(page);editor.requestFocus();
    }
    void field(String initial,int type,int flags){
        editor.setInputType(type);editor.setImeOptions((flags&EditorInfo.IME_MASK_ACTION)==0?EditorInfo.IME_ACTION_NONE|flags:flags);editor.setText(initial);editor.setSelection(initial.length());editor.requestFocus();
        InputMethodManager im=(InputMethodManager)getSystemService(INPUT_METHOD_SERVICE);im.restartInput(editor);
        editor.postDelayed(()->im.showSoftInput(editor,InputMethodManager.SHOW_IMPLICIT),200);
    }
}

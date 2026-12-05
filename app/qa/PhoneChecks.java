package ink.satz.test;

import android.os.SystemClock;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import org.json.*;

final class PhoneChecks {
    static JSONObject chrome(TypingTest t)throws Exception{
        android.accessibilityservice.AccessibilityServiceInfo info=t.ui.getServiceInfo();
        info.flags|=android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
        t.ui.setServiceInfo(info);
        t.shell("am force-stop com.android.chrome");
        t.shell("am start -W -a android.intent.action.VIEW -d about:blank -p com.android.chrome");
        t.ui.waitForIdle(500,5000);
        android.view.accessibility.AccessibilityNodeInfo url=null;
        for(int i=0;i<8;i++){
            url=chromeAddress(t);
            if(url!=null&&url.isFocused()&&t.keys().containsKey("Space"))break;
            if(url!=null){
                android.graphics.Rect bounds=new android.graphics.Rect();url.getBoundsInScreen(bounds);
                t.touch(bounds,0);
            }else t.shell("input keycombination 113 40");
            SystemClock.sleep(450);
        }
        t.find("Hide suggestions",false);
        t.shell("input keycombination 113 29");t.shell("input keyevent 67");
        t.ui.waitForIdle(300,4500);
        StringBuilder trace=new StringBuilder();
        for(char key:"tomorr".toCharArray()){
            t.tap(String.valueOf(key));url=chromeAddress(t);
            trace.append(" [").append(url==null?"missing":url.getText()).append("]");
        }
        try{t.tap(t.find("Suggest tomorrow",false));}
        catch(AssertionError failure){throw new AssertionError("Chrome synthetic address states"+trace+"; "+failure.getMessage());}
        SystemClock.sleep(250);url=chromeAddress(t);
        String text=url==null?"":String.valueOf(url.getText()).trim();
        if(!"tomorrow".equalsIgnoreCase(text))throw new AssertionError("Unexpected address-bar edit: "+text);
        if(t.keys().containsKey("Clipboard"))throw new AssertionError("Personal toolbar in protected Chrome field");
        return new JSONObject().put("application","Chrome address bar").put("dictionary_enabled_by_default",true)
            .put("default_dictionary_completion","tomorrow").put("private_clipboard_hidden",true);
    }
    private static android.view.accessibility.AccessibilityNodeInfo chromeAddress(TypingTest t){
        if(android.os.Build.VERSION.SDK_INT>=33)t.ui.clearCache();
        for(android.view.accessibility.AccessibilityWindowInfo window:t.ui.getWindows()){
            android.view.accessibility.AccessibilityNodeInfo root=window.getRoot();
            if(root==null)continue;
            for(android.view.accessibility.AccessibilityNodeInfo item:root.findAccessibilityNodeInfosByViewId("com.android.chrome:id/url_bar"))
                if(item.isVisibleToUser())return item;
        }
        return null;
    }
    static JSONObject acceptedContext(TypingTest t)throws Exception{
        String[][] cases={{"wir planen ","tomorr","tomorrow","quarzlotus"},
            {"send the ","nachri","Nachricht","amberlark"}};
        JSONObject hits=new JSONObject();
        for(String[] r:cases){
            t.field(r[0],t.TEXT,0);t.type(r[1]);t.tap(t.find("Suggest "+r[2],false));
            t.type(r[3]+" x");t.equal(r[0]+r[2]+" "+r[3]+" x");
            t.field(r[0]+r[2]+" ",t.TEXT,0);SystemClock.sleep(350);
            hits.put(r[3],t.keys().containsKey("Suggest "+r[3]));
        }
        t.field("use ",t.TEXT,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        t.type("tomorr");t.tap(t.find("Suggest tomorrow",false));t.type("silberkord x");t.equal("use tomorrow silberkord x");
        t.field("use ",t.TEXT,0);t.type("satzqa");t.tap(t.find("Suggest See you tomorrow",false));
        t.type("kiesulpe x");t.equal("use See you tomorrow kiesulpe x");
        t.field("use ",t.TEXT,0);t.type("satzhidden");t.tap(t.find("Suggest amberpin",false));
        t.type("kiesulpe x");t.equal("use amberpin kiesulpe x");
        return hits;
    }
    static JSONObject sentEndings(TypingTest t)throws Exception{
        int send=EditorInfo.IME_ACTION_SEND;
        t.field("",InputType.TYPE_CLASS_TEXT,send);t.type("morgen opalwolke");t.tap("Send");t.equal("Morgen opalwolke");
        if(t.host.action!=send)throw new AssertionError("Send was not dispatched");
        t.field("use ",InputType.TYPE_CLASS_TEXT,send);t.type("morgen kupferfarn ");t.tap("Send");t.equal("use morgen kupferfarn ");
        t.field("use ",InputType.TYPE_CLASS_TEXT,send|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        t.type("morgen silberblatt");t.tap("Send");t.equal("use morgen silberblatt");
        t.field("use ",InputType.TYPE_CLASS_TEXT,send);t.type("meetign");t.tap("Send");t.equal("use meetign");
        return new JSONObject().put("send_dispatched",true).put("literal_and_spacing_preserved",true);
    }
    static JSONObject repairs(TypingTest t)throws Exception{
        t.field("see you ",t.TEXT,0);
        t.type("tomorrroww");t.tap(t.find("Suggest tomorrow",false));t.equal("see you tomorrow ");
        t.field("eine ",t.TEXT,0);
        t.type("nachrrichtt");t.tap(t.find("Suggest Nachricht",false));t.equal("eine Nachricht ");
        t.field("Name ",t.TEXT,0);
        t.type("satzprrobenamme");t.tap(t.find("Suggest Satzprobename",false));t.equal("Name Satzprobename ");
        t.field("im Chat ",t.TEXT,0);
        t.type("tomorrroww");t.find("Suggest tomorrow",false);t.tap("Space");t.equal("im Chat tomorrroww ");
        t.field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);
        t.type("tomorrroww");
        for(String key:t.keys().keySet())if(key.startsWith("Suggest "))throw new AssertionError("Password suggestion exposed");
        return new JSONObject().put("english_two_edits",true).put("german_two_edits",true)
            .put("personal_dictionary_two_edits",true).put("mixed_literal_on_space",true).put("password_strip_hidden",true);
    }
    static JSONObject run(TypingTest t)throws Exception{
        t.field("red blue",t.TEXT,0);
        if(t.keys().get("y").centerY()<t.keys().get("z").centerY())t.tool("Layout");
        t.field("das ",t.TEXT,0);t.type("isz ");t.equal("das ist ");t.tap("Delete");t.equal("das isz");
        t.field("this ",t.TEXT,0);t.type("isz ");t.equal("this is ");
        t.field("Das Buffet ",t.TEXT,0);t.type("isz ");t.equal("Das Buffet ist ");
        t.field("sehr ",t.TEXT,0);t.type("guz ");t.equal("sehr gut ");
        t.field("thank ",t.TEXT,0);t.type("yoz ");t.equal("thank you ");
        t.mark("German and English context resolve three-letter final-key slips on QWERTZ");
        t.field("",t.TEXT,0);t.type("hallo ");t.equal("Hallo ");
        t.field("Name ",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);t.type("isz ");t.equal("Name isz ");
        t.mark("QWERTZ isz becomes ist on Space, undo restores isz, Hallo and passwords stay literal");
        t.field("red blue",t.TEXT,0);
        int layoutY=t.keys().get("y").centerY();
        android.graphics.Rect key=t.keys().get("Space");EverydayChecks gesture=new EverydayChecks(t);
        int step=Math.round(14*t.host.getResources().getDisplayMetrics().density);
        int x=key.centerX(),y=key.centerY();long down=SystemClock.uptimeMillis();
        gesture.event(down,0,x,y);SystemClock.sleep(750);gesture.event(down,2,x-step*3-2,y);
        SystemClock.sleep(120);gesture.event(down,2,x-step-2,y);gesture.event(down,1,x-step-2,y);
        SystemClock.sleep(160);t.type("x");t.equal("red bluxe");
        if(layoutY!=t.keys().get("y").centerY())throw new AssertionError("Space changed layout");
        t.mark("held Space moves the cursor in both directions and keeps layout");
        t.field("the meetign, later",t.TEXT,0);
        t.runOnMainSync(()->t.host.editor.setSelection(7));
        t.tap(t.find("Suggest meeting",false));t.equal("the meeting, later");
        t.field("the reoprt later",t.TEXT,0);
        t.runOnMainSync(()->t.host.editor.setSelection(10));
        t.tap(t.find("Suggest report",false));t.equal("the report later");
        t.field("the meetign x",t.TEXT,0);
        t.tap("Delete");t.tap("Delete");t.equal("the meetign");
        t.tap(t.find("Suggest meeting",false));t.equal("the meeting ");
        t.field("the red, later",t.TEXT,0);
        t.runOnMainSync(()->t.host.editor.setSelection(6));SystemClock.sleep(260);
        t.type("x");t.equal("the rexd, later");
        t.mark("revisited corrections preserve punctuation and suffix, resume after deleting back, and allow literal insertion");
        t.field("das is weiter",t.TEXT,0);
        t.runOnMainSync(()->t.host.editor.setSelection(6));SystemClock.sleep(260);
        t.type("z ");t.equal("das ist weiter");
        t.tap("Delete");t.equal("das isz weiter");
        t.field("the meetignx later",t.TEXT,0);
        t.runOnMainSync(()->t.host.editor.setSelection(12));SystemClock.sleep(260);
        t.tap("Delete");t.tap("Space");t.equal("the meeting later");
        t.field("das isz",t.TEXT,0);t.tap("Space");t.equal("das isz ");
        t.field("the red, later",t.TEXT,0);
        t.runOnMainSync(()->t.host.editor.setSelection(6));SystemClock.sleep(260);
        t.tap("Space");t.equal("the re d, later");
        t.mark("Space corrects an edited word on append and deletion, retains its separator on undo, and permits literal splits");
        t.field("please ",t.TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,0);
        if(t.keys().containsKey("Hide suggestions"))throw new AssertionError("ordinary prose treated as private");
        t.type("meetign ");t.equal("please meeting ");
        t.mark("ordinary multiline prose with the no-suggestions hint retains correction");
        t.field("send obsolete",t.TEXT,0);
        t.runOnMainSync(()->t.host.editor.setSelection(5,13));SystemClock.sleep(250);
        t.type("meetign ");t.equal("send meeting ");
        t.mark("replacing selected text starts a new correctable word");
        t.field("use ",t.TEXT,0);t.type("quarzlupix");t.tap("Delete");t.type("t x");t.equal("use quarzlupit x");
        t.field("use ",t.TEXT,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);t.type("opalnuvix");t.tap("Delete");t.type("t x");t.equal("use opalnuvit x");
        t.field("send ",t.TEXT,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);t.type("teh ");t.equal("send the ");
        t.tap("Delete");t.equal("send teh");t.mark("short typo corrected and undone with personalization forbidden");
        t.field("please ",t.TEXT,0);t.type("meetign ");t.equal("please meeting ");
        t.tap("Delete");t.equal("please meetign");t.tap("Space");t.equal("please meetign ");
        t.mark("automatic correction, single backspace undo and literal recommit");
        t.field("eine ",t.TEXT,0);t.type("nachrihct ");t.equal("eine Nachricht ");
        t.field("eine ",t.TEXT,0);t.tap("Shift");t.type("nachrihct");
        t.find("Suggest Nachricht",false);t.tap("Space");t.equal("eine Nachrihct ");
        t.field("eine ",t.TEXT,0);t.tap("Shift");t.type("nachrihct");
        t.tap(t.find("Suggest Nachricht",false));t.equal("eine Nachricht ");
        t.mark("manual capitals keep literal on Space and offer a tappable noun correction");
        t.field("send the ",t.TEXT,0);t.type("reoprt ");t.equal("send the report ");
        t.runOnMainSync(()->t.host.editor.setSelection(4));SystemClock.sleep(300);t.tap("Delete");t.equal("sen the report ");
        t.mark("German and English correction and stale undo after cursor movement");
        t.field("current ",t.TEXT,0);t.type("statee ");t.equal("current state ");
        t.field("ein ",t.TEXT,0);t.type("kiilogramm ");t.equal("ein Kilogramm ");
        t.mark("preceding word resolves an otherwise ambiguous German and English misspelling");
        t.field("we call it Meetign. use ",t.TEXT,0);t.type("meetign ");t.equal("we call it Meetign. use meetign ");
        t.field("Name ",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PERSON_NAME,0);t.type("meetign ");t.equal("Name meetign ");
        t.mark("editor-local spelling and name-field protection");
        t.field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        t.find("Hide suggestions",false);t.type("tomorr");
        t.tap(t.find("Suggest tomorrow",false));t.equal("tomorrow ");
        if(t.keys().containsKey("Clipboard"))throw new AssertionError("Private tools exposed");
        t.field("",InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,0);
        if(t.keys().containsKey("Suggest words"))throw new AssertionError("Password override");
        t.type("meetign ");t.equal("meetign ");t.mark("per-field generic suggestions and protected password");
        t.field("",t.TEXT,0);t.tap("Symbols");t.tap("_");t.tap("[");t.tap("]");t.tap("?");t.equal("_[]?");
        t.mark("extra visible symbol row");
        return new JSONObject().put("passed",t.passed);
    }
}


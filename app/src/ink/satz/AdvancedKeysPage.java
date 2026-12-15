package ink.satz;

import android.content.SharedPreferences;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.*;
import android.widget.*;
import java.util.*;
import static ink.satz.Style.*;
import ink.satz.keyboard.R;

/**
 * Settings page "Advanced keys" (docs/research/erweiterte-anpassung.md, stage 1): the person's own key assignment.
 * A warning first, then a picture of one keyboard layer drawn with the keyboard's own caps (AlternateKeys.KeyFace in the
 * chosen design). On the letter layer a tap on a letter chooses the sign its long press gives; on the symbol layers two
 * taps swap two signs; the number layer chooses phone or calculator order. Below, every change in words, each one
 * undone by a tap, and "Reset all". Everything is a plain setting (KeyCustom); nothing typed is read or kept.
 */
final class AdvancedKeysPage {
    static final String PAGE="Advanced keys";
    private final Settings a;private final SharedPreferences prefs;private final Runnable redraw;
    /** Shown layer (0 letters, 1 "?123", 2 "=\<", 3 digits) and, on a symbol layer, the first sign of a swap (-1 none). */
    private int layer;private int picked=-1;
    private Kit ui;

    AdvancedKeysPage(Settings a,SharedPreferences prefs,Runnable redraw){this.a=a;this.prefs=prefs;this.redraw=redraw;}

    /** The page is entered anew: start on the letters with nothing picked. */
    void reset(){layer=0;picked=-1;}

    void build(Kit ui,LinearLayout body){
        this.ui=ui;Theme t=ui.t;KeyCustom custom=KeyCustom.of(prefs);boolean german=german();
        ui.subtitle(body,a.getString(R.string.adv_intro));
        LinearLayout card=ui.card(body);
        ui.inlineNotice(card,t.warning,a.getString(R.string.adv_warning_title),a.getString(R.string.adv_warning_body));
        layers(card);
        LinearLayout picture=ui.add(card,keyboard(custom,german),ROW_PAD_V);
        picture.setContentDescription(null);
        if(layer==3){
            LinearLayout group=ui.column();ui.add(card,group,INLINE_GAP);
            String name=a.getString(R.string.adv_numpad);String[] orders=a.getResources().getStringArray(R.array.adv_numpad_orders);
            ui.valueRow(group,0,name,orders[custom.calculator?1:0],()->ui.choice(name,orders,custom.calculator?1:0,null,
                i->{prefs.edit().putString("numpad",i==1?"calc":"phone").apply();redraw.run();},a.getString(android.R.string.cancel)));
        }else{
            String hint=layer==0?a.getString(R.string.adv_hint_letters)
                :picked>=0?a.getString(R.string.adv_hint_swap_second,String.valueOf(custom.symbols.charAt(picked)))
                :a.getString(R.string.adv_hint_symbols);
            TextView caption=ui.caption(card,hint);caption.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            if(layer==0){LinearLayout group=ui.column();ui.add(card,group,INLINE_GAP);periodRow(group,custom);}
        }
        changes(body,custom,german);
    }

    private boolean german(){return !Lang.englishOnly(prefs)&&prefs.getString("layout","QWERTZ").equals("QWERTZ");}

    // ---- layer chips ------------------------------------------------------------------------------

    /** Chips as in the design browser (DesignPage.chip): the chosen one filled with the accent. */
    private void layers(LinearLayout card){
        // DESIGN-TODO: a segmented control would fit four fixed layers better than chips; Kit has none yet, so the
        // filter chips of the design browser stand in (same look, same size).
        String[] names=a.getResources().getStringArray(R.array.adv_layers);
        ViewGroup row=ui.legend(INLINE_GAP);ui.add(card,row,ROW_PAD_V);
        for(int i=0;i<names.length;i++){
            int index=i;boolean on=i==layer;Theme t=ui.t;
            TextView v=ui.text(names[i],Type.LABEL,on?t.textOnAccent:t.textSecondary);v.setGravity(Gravity.CENTER);v.setPadding(ui.d(CHIP_PAD_H),0,ui.d(CHIP_PAD_H),0);
            v.setMinHeight(ui.d(CHIP_H));v.setMinWidth(ui.d(TOUCH_MIN));v.setBackground(pressable(a,on?t.accent:t.surfaceHigh,R_FULL));v.setSelected(on);
            if(Build.VERSION.SDK_INT>=30&&on)v.setStateDescription(a.getString(R.string.design_selected));
            v.setOnClickListener(x->{if(layer==index)return;tick(x);layer=index;picked=-1;redraw.run();});
            row.addView(v,new ViewGroup.LayoutParams(-2,ui.d(CHIP_H)));
        }
    }

    // ---- the keyboard picture ---------------------------------------------------------------------

    private LinearLayout keyboard(KeyCustom custom,boolean german){
        KeyboardTheme.Look look=KeyboardTheme.current(a,prefs);
        LinearLayout board=ui.column();board.setBackground(look.backdrop());board.setPadding(ui.d(PICTURE_PAD_H),ui.d(PICTURE_PAD_V),ui.d(PICTURE_PAD_H),ui.d(PICTURE_PAD_V));
        int r=ui.d(R_INNER);
        board.setOutlineProvider(new ViewOutlineProvider(){@Override public void getOutline(View v,Outline o){o.setRoundRect(0,0,v.getWidth(),v.getHeight(),r);}});board.setClipToOutline(true);
        if(layer==0){
            LetterGeometry g=LetterGeometry.of(german,prefs.getBoolean("umlautKeys",false));
            LinearLayout row=keyRow(board);for(char c:g.top.letters.toCharArray())letter(row,look,custom,german,c);
            row=keyRow(board);spacer(row,g.middle.sideWeight);for(char c:g.middle.letters.toCharArray())letter(row,look,custom,german,c);spacer(row,g.middle.sideWeight);
            row=keyRow(board);sign(row,look,"Shift",g.bottom.sideWeight);for(char c:g.bottom.letters.toCharArray())letter(row,look,custom,german,c);sign(row,look,"Delete",LetterGeometry.CONTROL_WEIGHT);
        }else if(layer<3){
            int base=(layer-1)*KeyCustom.LAYER,at=base;
            for(int line=0;line<4;line++){
                LinearLayout row=keyRow(board);String signs=custom.symbolRow(layer-1,line);
                if(line==3)label(row,look,layer==1?"=\\<":"123",LetterGeometry.CONTROL_WEIGHT+LetterGeometry.LETTER_WEIGHT);
                for(int i=0;i<signs.length();i++,at++)symbol(row,look,custom,at);
                if(line==3)sign(row,look,"Delete",LetterGeometry.CONTROL_WEIGHT);
            }
        }else{
            for(String digits:custom.numberRows()){LinearLayout row=keyRow(board);for(char c:digits.toCharArray())face(row,look,String.valueOf(c),"",1,false,false,null,null);}
            LinearLayout row=keyRow(board);label(row,look,"−",1);face(row,look,"0","",1,false,false,null,null);label(row,look,".",1);sign(row,look,"Delete",1);
        }
        return board;
    }
    private LinearLayout keyRow(LinearLayout board){
        LinearLayout row=ui.line();board.addView(row,new LinearLayout.LayoutParams(-1,ui.d(PICTURE_KEY_ROW)));return row;
    }
    private void spacer(LinearLayout row,float w){if(w>0)row.addView(new View(a),new LinearLayout.LayoutParams(0,1,w));}
    private void letter(LinearLayout row,KeyboardTheme.Look look,KeyCustom custom,boolean german,char c){
        // The corner shows what the keyboard shows there (Board.character): the first choice of the hold, and nothing
        // when the setting "hints" is off. The description names that first choice either way.
        boolean aUmlaut=prefs.getBoolean("aUmlaut",false);String l=String.valueOf(c),first=custom.primary(l,german,aUmlaut),hint=prefs.getBoolean("hints",true)?first:"";
        // Only a-z carry a sign; the umlaut keys of the German layout have none and stay as they are.
        boolean editable=!AlternateKeys.symbol(l,german).isEmpty();boolean changed=custom.hintChanged(l,german);
        String description=editable?a.getString(changed?R.string.adv_key_changed:R.string.adv_key,l,first):l;
        face(row,look,l,hint,LetterGeometry.LETTER_WEIGHT,changed,false,description,editable?()->chooseHint(l,custom,german):null);
    }
    private void symbol(LinearLayout row,KeyboardTheme.Look look,KeyCustom custom,int at){
        String s=String.valueOf(custom.symbols.charAt(at));boolean changed=custom.symbols.charAt(at)!=KeyCustom.SYMBOLS.charAt(at);
        String description=a.getString(changed?R.string.adv_sign_moved:R.string.adv_sign,s);
        face(row,look,s,"",LetterGeometry.LETTER_WEIGHT,changed,at==picked,description,()->pickSymbol(at,custom));
    }
    /** One key: its cap in the design, the label, a dot in the app's accent when changed, a ring when picked. */
    private void face(LinearLayout row,KeyboardTheme.Look look,String text,String hint,float weight,boolean changed,boolean ring,String description,Runnable tap){
        float density=a.getResources().getDisplayMetrics().density;Theme t=ui.t;
        FrameLayout key=new FrameLayout(a);
        AlternateKeys.KeyFace face=new AlternateKeys.KeyFace(a,look,text,hint,text.length()==1&&Character.isLetter(text.charAt(0))?PICTURE_LETTER:PICTURE_SIGN);
        face.setBackground(look.cap(KeyboardTheme.Part.LETTER,density));face.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        key.addView(face,new FrameLayout.LayoutParams(-1,-1));
        if(changed){
            View dot=new View(a);GradientDrawable d=new GradientDrawable();d.setShape(GradientDrawable.OVAL);d.setColor(t.accent);dot.setBackground(d);
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(ui.d(STATUS_DOT),ui.d(STATUS_DOT),Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL);lp.bottomMargin=ui.d(PICTURE_DOT_INSET);key.addView(dot,lp);
        }
        if(ring){GradientDrawable g=new GradientDrawable();g.setCornerRadius(ui.d(PICTURE_RING_R));g.setStroke(ui.d(PICTURE_RING),t.accent);key.setForeground(g);key.setSelected(true);}
        if(tap!=null){
            key.setContentDescription(description);key.setFocusable(true);
            key.setOnClickListener(v->{tick(v);tap.run();});
            key.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName(Button.class.getName());}});
        }else key.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(key,new LinearLayout.LayoutParams(0,-1,weight));
    }
    private void label(LinearLayout row,KeyboardTheme.Look look,String s,float weight){
        float density=a.getResources().getDisplayMetrics().density;
        TextView v=Style.label(a,s,PICTURE_CONTROL*look.scale(),look.text(KeyboardTheme.Part.MODIFIER));v.setGravity(Gravity.CENTER);v.setSingleLine(true);
        android.graphics.Typeface type=look.typeface(a);if(type!=null)v.setTypeface(type);
        v.setBackground(look.cap(KeyboardTheme.Part.MODIFIER,density));v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(v,new LinearLayout.LayoutParams(0,-1,weight));
    }
    private void sign(LinearLayout row,KeyboardTheme.Look look,String name,float weight){
        float density=a.getResources().getDisplayMetrics().density;
        View v=new Icon(a,name,look.text(KeyboardTheme.Part.MODIFIER));v.setBackground(look.cap(KeyboardTheme.Part.MODIFIER,density));v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(v,new LinearLayout.LayoutParams(0,-1,weight));
    }

    // ---- editing ----------------------------------------------------------------------------------

    /**
     * What holding the period gives (maintainer, 2026-12-15): nothing by default, since "?" and "!" already sit on letters;
     * the sentence signs to slide over, as in 0.11.0 and 0.11.1; or one sign of the person's choice.
     */
    private void periodRow(LinearLayout group,KeyCustom custom){
        String name=a.getString(R.string.adv_period);String[] options=a.getResources().getStringArray(R.array.adv_period_options);
        int now=custom.period.isEmpty()?0:custom.period.length()>1?1:2;
        ui.valueRow(group,0,name,now==2?custom.period:options[now],()->ui.choice(name,options,now,null,i->{
            if(i==0)store("periodHold","");else if(i==1)store("periodHold",KeyCustom.PERIOD_SET);else choosePeriodSign(custom);
        },a.getString(android.R.string.cancel)));
    }
    private void choosePeriodSign(KeyCustom custom){
        Kit.Ask ask=ui.ask(a.getString(R.string.adv_period_title),a.getString(R.string.adv_period_body));
        signs(ask,custom.period.length()==1?custom.period:"","",s->store("periodHold",s));
        ask.action(a.getString(android.R.string.cancel),Kit.QUIET,null);ask.show();
    }
    /** The card for one letter: every sign of the symbol layers as a button, the current one in the accent. */
    private void chooseHint(String letter,KeyCustom custom,boolean german){
        boolean aUmlaut=prefs.getBoolean("aUmlaut",false);String current=custom.primary(letter,german,aUmlaut),builtIn=KeyCustom.builtInPrimary(letter,german,aUmlaut,Lang.englishOnly(prefs));
        Kit.Ask ask=ui.ask(a.getString(R.string.adv_letter_title,letter),a.getString(R.string.adv_letter_body));
        signs(ask,current,builtIn,s->store("hintKeys",custom.withHint(letter,s.equals(builtIn)?null:s,german)));
        ask.action(a.getString(android.R.string.cancel),Kit.QUIET,null);
        if(custom.chosen(letter))ask.action(a.getString(R.string.adv_reset_to,builtIn),Kit.TONAL,()->store("hintKeys",custom.withHint(letter,null,german)));
        ask.show();
    }
    /** Every sign of the symbol layers as a button in the card, the current one in the accent; a tap closes the card and picks it. */
    private void signs(Kit.Ask ask,String current,String builtIn,java.util.function.Consumer<String> pick){
        Theme t=ui.t;ViewGroup grid=ui.legend(INLINE_GAP);ask.inset().addView(grid,Kit.fill());
        for(String s:KeyCustom.choices()){
            boolean on=s.equals(current);
            TextView v=ui.text(s,Type.ROW_TITLE,on?t.textOnAccent:t.textPrimary);v.setGravity(Gravity.CENTER);
            v.setBackground(pressable(a,on?t.accent:t.surfaceHigh,R_SMALL));v.setSelected(on);
            // The flow measures its children by their content, so the size of a button comes from its minimum size.
            v.setMinWidth(ui.d(SIGN_BUTTON));v.setMinHeight(ui.d(SIGN_BUTTON));v.setMinimumWidth(ui.d(SIGN_BUTTON));v.setMinimumHeight(ui.d(SIGN_BUTTON));
            v.setContentDescription(s.equals(builtIn)?a.getString(R.string.adv_sign_builtin,s):s);
            if(Build.VERSION.SDK_INT>=30&&on)v.setStateDescription(a.getString(R.string.design_selected));
            v.setOnClickListener(x->{tick(x);ask.close();pick.accept(s);});
            grid.addView(v,new ViewGroup.LayoutParams(ui.d(SIGN_BUTTON),ui.d(SIGN_BUTTON)));
        }
    }
    /** First tap picks a sign, a tap on another swaps the two, a tap on the picked one lets it go. */
    private void pickSymbol(int at,KeyCustom custom){
        if(picked<0){picked=at;redraw.run();return;}
        int first=picked;picked=-1;
        if(first==at){redraw.run();return;}
        store("symbolKeys",custom.withSwap(first,at));
    }
    private void store(String key,String value){
        SharedPreferences.Editor e=prefs.edit();
        if(value.isEmpty()||(key.equals("symbolKeys")&&value.equals(KeyCustom.SYMBOLS)))e.remove(key);else e.putString(key,value);
        e.apply();redraw.run();
    }

    // ---- the list of changes ----------------------------------------------------------------------

    private void changes(LinearLayout body,KeyCustom custom,boolean german){
        int count=custom.changes(german);
        if(count>0)ui.sectionLabel(body,a.getString(R.string.adv_changes),String.valueOf(count));else ui.sectionLabel(body,a.getString(R.string.adv_changes));
        LinearLayout group=ui.settingsGroup(body);
        // A sign chosen under the other layout can equal this layout's own: it is not listed, but "Reset all" still clears it.
        boolean stored=prefs.contains("hintKeys")||prefs.contains("symbolKeys")||prefs.contains("numpad")||prefs.contains("periodHold");
        if(count==0){ui.row(group,0,false,a.getString(R.string.adv_none),a.getString(R.string.adv_none_detail),null,null);if(!stored)return;}
        boolean aUmlaut=prefs.getBoolean("aUmlaut",false);
        for(String l:custom.changedHints(german)){
            String title=a.getString(R.string.adv_change_hint,l),detail=a.getString(R.string.adv_change_hint_detail,custom.primary(l,german,aUmlaut),KeyCustom.builtInPrimary(l,german,aUmlaut,Lang.englishOnly(prefs)));
            undoRow(group,title,detail,()->store("hintKeys",custom.withHint(l,null,german)));
        }
        String[] layerNames=a.getResources().getStringArray(R.array.adv_layers);
        for(int[] move:custom.moves()){
            StringBuilder signs=new StringBuilder();boolean one=true;int first=move[0]/KeyCustom.LAYER;
            for(int i=0;i<move.length;i++){if(i>0)signs.append(move.length==2?" ↔ ":" → ");signs.append(KeyCustom.SYMBOLS.charAt(move[i]));if(move[i]/KeyCustom.LAYER!=first)one=false;}
            String where=one?layerNames[first+1]:a.getString(R.string.adv_change_both,layerNames[1],layerNames[2]);
            String detail=a.getString(move.length==2?R.string.adv_change_swap_detail:R.string.adv_change_ring_detail,where);
            undoRow(group,signs.toString(),detail,()->store("symbolKeys",custom.withoutMove(move)));
        }
        if(!custom.period.isEmpty())undoRow(group,a.getString(R.string.adv_change_hint,"."),a.getString(R.string.adv_change_period_detail,custom.period.length()>1?KeyCustom.PERIOD_SIGNS.replace(""," ").trim():custom.period),()->store("periodHold",""));
        if(custom.calculator)undoRow(group,a.getString(R.string.adv_change_numpad),a.getString(R.string.adv_change_numpad_detail),()->{prefs.edit().remove("numpad").apply();redraw.run();});
        ui.destructiveRow(group,a.getString(R.string.adv_reset_all),()->ui.confirm(a.getString(R.string.adv_reset_all_question),a.getString(R.string.adv_reset_all_detail),
            a.getString(R.string.adv_reset),true,()->{prefs.edit().remove("hintKeys").remove("symbolKeys").remove("numpad").remove("periodHold").apply();picked=-1;redraw.run();},a.getString(android.R.string.cancel)));
    }
    /** A change in words; a tap takes it back. The trailing sign says so, and TalkBack reads the row as "undo". */
    private void undoRow(LinearLayout group,String title,String detail,Runnable undo){
        ImageView back=ui.icon(R.drawable.ic_lucide_rotate_ccw,ICON_INLINE,ui.t.accent);back.setContentDescription(a.getString(R.string.adv_undo));
        ui.row(group,0,false,title,detail,back,undo);
    }
}

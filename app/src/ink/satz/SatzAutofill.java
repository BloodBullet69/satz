package ink.satz;

import android.app.PendingIntent;
import android.app.assist.AssistStructure;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.CancellationSignal;
import android.service.autofill.*;
import android.view.View;
import android.view.autofill.AutofillId;
import android.view.autofill.AutofillValue;
import android.widget.RemoteViews;
import java.util.*;

/**
 * Satz as Android autofill service (variant B, docs/research/formular-ausfuellen.md): one tap fills name, address, e-mail and
 * phone from the profile the writer typed in the settings into every field of a form; in an e-mail or phone field each
 * further address or number is one more suggestion (docs/research/meine-angaben-mehrere.md). Only active when the writer chose Satz in
 * the Android settings. Reads of other apps only how their fields describe themselves (ProfileFields), never their contents;
 * never offers to save (no SaveInfo), never fills passwords, codes or cards. Off with learning, personal details or private mode.
 */
public final class SatzAutofill extends AutofillService {
    /** English only shows every text in English (Lang). */
    private final Lang.Texts texts=new Lang.Texts();
    @Override public android.content.res.Resources getResources(){return texts.of(this,super.getResources());}
    /** One field of the form: its id, its slot, whether it may be filled (sure, or in focus) and whether it has the focus. */
    private static final class Found {
        final AutofillId id;final ProfileFields.Slot slot;final String section;final boolean offered,focused;
        Found(AutofillId id,ProfileFields.Slot slot,String section,boolean offered,boolean focused){
            this.id=id;this.slot=slot;this.section=section;this.offered=offered;this.focused=focused;}
    }

    @Override public void onFillRequest(FillRequest request,CancellationSignal cancel,FillCallback callback){
        try{
            List<FillContext> contexts=request.getFillContexts();
            AssistStructure structure=contexts.get(contexts.size()-1).getStructure();
            android.content.ComponentName app=structure.getActivityComponent();
            if(!allowed()||app==null||getPackageName().equals(app.getPackageName())){callback.onSuccess(null);return;}
            List<Found> fields=new ArrayList<>();
            for(int i=0;i<structure.getWindowNodeCount();i++)walk(structure.getWindowNodeAt(i).getRootViewNode(),fields);
            Found focused=null;for(Found f:fields)if(f.focused)focused=f;Found focus=focused;
            // Only a form field of the profile asks; a password, code or unknown field in focus gets nothing from Satz.
            if(focus==null||focus.slot==null||focus.slot==ProfileFields.Slot.SECRET){callback.onSuccess(null);return;}
            Object inline=Build.VERSION.SDK_INT>=30?request.getInlineSuggestionsRequest():null;
            Profile.get(this).read(profile->{
                if(cancel.isCanceled())return;
                try{callback.onSuccess(profile==null?null:response(fields,focus,profile,inline));}
                catch(RuntimeException e){callback.onSuccess(null);}
            });
        }catch(RuntimeException e){callback.onSuccess(null);}
    }
    @Override public void onSaveRequest(SaveRequest request,SaveCallback callback){callback.onSuccess();}

    private boolean allowed(){
        SharedPreferences p=getSharedPreferences("preferences",MODE_PRIVATE);
        return p.getBoolean("learn",true)&&p.getBoolean("learnEntries",true)&&!LearnPause.privateNow(p);
    }

    /** Text fields of the form with what they ask for; nothing of their contents is read. */
    private static void walk(AssistStructure.ViewNode node,List<Found> out){
        if(node==null)return;
        if(node.getVisibility()!=View.VISIBLE)return;
        AutofillId id=node.getAutofillId();
        if(id!=null&&node.getAutofillType()==View.AUTOFILL_TYPE_TEXT&&node.getImportantForAutofill()!=View.IMPORTANT_FOR_AUTOFILL_NO
            &&node.getImportantForAutofill()!=View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS){
            String htmlType=null,autocomplete=null,prediction=null;List<String> words=new ArrayList<>();
            android.view.ViewStructure.HtmlInfo html=node.getHtmlInfo();
            if(html!=null&&html.getAttributes()!=null)for(android.util.Pair<String,String> a:html.getAttributes()){
                if(a.first==null||a.second==null)continue;
                switch(a.first){
                case "type":htmlType=a.second;break;
                case "autocomplete":autocomplete=a.second;break;
                // Chrome adds its own field predictions (ADDRESS_HOME_ZIP, NAME_FIRST) under these names.
                case "name":case "id":case "label":case "placeholder":case "aria-label":words.add(a.second);break;
                case "ua-autofill-hints":case "crowdsourcing-autofill-hints":case "computed-autofill-hints":
                    // One type only; a list of possible types is not a prediction to fill several values from.
                    if(prediction==null&&!a.second.trim().isEmpty())prediction=a.second.trim().split("[,\\s]+")[0];break;
                default:break;
                }
            }
            if(node.getHint()!=null)words.add(node.getHint());
            if(node.getIdEntry()!=null)words.add(node.getIdEntry());
            if(node.getContentDescription()!=null)words.add(node.getContentDescription().toString());
            ProfileFields.Match match=ProfileFields.match(node.getAutofillHints(),htmlType,autocomplete,prediction,node.getInputType(),words.toArray(new String[0]));
            // A field read from words alone is filled only when it has the focus itself, never as part of the rest of the form.
            boolean focused=node.isFocused();
            out.add(new Found(id,match.slot,ProfileFields.section(autocomplete),match.sure||focused,focused));
        }
        if(node.getImportantForAutofill()==View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            ||node.getImportantForAutofill()==View.IMPORTANT_FOR_AUTOFILL_YES_EXCLUDE_DESCENDANTS)return;
        for(int i=0;i<node.getChildCount();i++)walk(node.getChildAt(i),out);
    }

    /** One data set for the whole form, and one more for each further e-mail address and phone number. A field shows the value
     *  it will get, in the menu and as a chip in the keyboard; a further address or number shows only in the fields of its kind
     *  (a field without a presentation is filled but does not offer the data set). */
    private FillResponse response(List<Found> fields,Found focus,Profile.Details profile,Object inlineRequest){
        ProfileFields.Slot[] slots=new ProfileFields.Slot[fields.size()];String[] sections=new String[slots.length];boolean[] offered=new boolean[slots.length];
        for(int i=0;i<slots.length;i++){slots[i]=fields.get(i).slot;sections[i]=fields.get(i).section;offered[i]=fields.get(i).offered;}
        // The whole form decides the values (a house number field of its own keeps the number out of the street); only fields
        // that may be filled get one.
        List<ProfileFields.Offer> sets=ProfileFields.datasets(slots,sections,offered,fields.indexOf(focus),profile);
        if(sets.isEmpty())return null;
        FillResponse.Builder response=new FillResponse.Builder();
        // No more chips in one field than the keyboard asked for; a further address beyond that stays in the menu at the field.
        int chips=Build.VERSION.SDK_INT>=30&&inlineRequest instanceof android.view.inputmethod.InlineSuggestionsRequest
            ?((android.view.inputmethod.InlineSuggestionsRequest)inlineRequest).getMaxSuggestionCount():0;
        int[] shown=new int[ProfileFields.Slot.values().length];
        for(ProfileFields.Offer set:sets){
            // How many data sets a field of this kind shows before this one: the first, and the earlier ones of its kind.
            int before=set.only==null?0:++shown[set.only.ordinal()];
            Dataset.Builder data=new Dataset.Builder();
            for(int i=0;i<set.values.length;i++){
                String text=set.values[i];if(text==null)continue;
                AutofillValue value=AutofillValue.forText(text);
                if(set.only!=null&&slots[i]!=set.only){data.setValue(fields.get(i).id,value);continue;}
                RemoteViews menu=new RemoteViews(getPackageName(),android.R.layout.simple_list_item_1);menu.setTextViewText(android.R.id.text1,text);
                InlinePresentation chip=before<chips?chip(inlineRequest,text):null;
                if(chip!=null)data.setValue(fields.get(i).id,value,menu,chip);else data.setValue(fields.get(i).id,value,menu);
            }
            response.addDataset(data.build());
        }
        return response.build();
    }
    /** The chip in the format androidx.autofill.inline v1 renders: the value as title, tapping the attribution opens the profile. */
    private InlinePresentation chip(Object request,String title){
        if(!(request instanceof android.view.inputmethod.InlineSuggestionsRequest))return null;
        List<android.widget.inline.InlinePresentationSpec> specs=((android.view.inputmethod.InlineSuggestionsRequest)request).getInlinePresentationSpecs();
        if(specs.isEmpty())return null;
        android.app.slice.Slice.Builder slice=new android.app.slice.Slice.Builder(android.net.Uri.parse("inline.slice"),
            new android.app.slice.SliceSpec("androidx.autofill.inline.ui.version:v1",1));
        slice.addText(title,null,Collections.singletonList("inline_title"));
        Intent open=new Intent(this,Settings.class).putExtra("page","Personal details").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent attribution=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        slice.addAction(attribution,new android.app.slice.Slice.Builder(slice).addHints(Collections.singletonList("inline_attribution")).build(),null);
        return new InlinePresentation(slice.build(),specs.get(0),false);
    }
}

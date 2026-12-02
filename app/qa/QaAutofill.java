package ink.satz.test;
import android.app.PendingIntent;
import android.app.assist.AssistStructure;
import android.app.slice.Slice;
import android.app.slice.SliceSpec;
import android.content.Intent;
import android.net.Uri;
import android.os.CancellationSignal;
import android.service.autofill.*;
import android.text.InputType;
import android.view.autofill.*;
import android.widget.RemoteViews;
import android.widget.inline.InlinePresentationSpec;
import java.util.*;

/** Test-only autofill service for the emulator: offers one synthetic address for fields with autofill hints, as an inline
 *  chip (drawn with the IME's style) and as the usual menu. Fills a password field only in a login form (a field with the
 *  hint username, Fixture --es form login), with a synthetic value, as a password manager would. Not part of the keyboard. */
public class QaAutofill extends AutofillService {
    static final Map<String,String> VALUES=new HashMap<>();
    static{
        VALUES.put("name","Erika Mustermann");VALUES.put("postalAddressStreetAddress","Musterstraße 1");
        VALUES.put("postalCode","12345");VALUES.put("postalAddressLocality","Musterstadt");VALUES.put("emailAddress","qa@example.org");
        VALUES.put("username","qa-user");VALUES.put("password","qa-secret");
    }
    @Override public void onFillRequest(FillRequest request,CancellationSignal cancel,FillCallback callback){
        List<FillContext> contexts=request.getFillContexts();AssistStructure structure=contexts.get(contexts.size()-1).getStructure();
        Map<AutofillId,String> fields=new LinkedHashMap<>();List<AutofillId> secrets=new ArrayList<>();
        for(int i=0;i<structure.getWindowNodeCount();i++)walk(structure.getWindowNodeAt(i).getRootViewNode(),fields,secrets);
        boolean login=fields.containsValue("username");if(login)for(AutofillId id:secrets)fields.put(id,"password");
        if(fields.isEmpty()){callback.onSuccess(null);return;}
        RemoteViews menu=new RemoteViews(getPackageName(),android.R.layout.simple_list_item_1);menu.setTextViewText(android.R.id.text1,login?"Satz QA login":"Satz QA address");
        android.service.autofill.InlinePresentation inline=null,vault=null;android.view.inputmethod.InlineSuggestionsRequest ime=request.getInlineSuggestionsRequest();
        if(ime!=null&&!ime.getInlinePresentationSpecs().isEmpty()){
            InlinePresentationSpec spec=ime.getInlinePresentationSpecs().get(0);inline=chip(spec,login?"Satz QA login":"Satz QA address",false);vault=chip(spec,"QA vault",true);
        }
        Dataset.Builder data=new Dataset.Builder();
        // Without an inline request (keyboard not connected yet, or its bar switch off) the menu alone; a null inline view is not allowed.
        for(Map.Entry<AutofillId,String> f:fields.entrySet()){AutofillValue value=AutofillValue.forText(VALUES.get(f.getValue()));
            if(inline!=null)data.setValue(f.getKey(),value,menu,inline);else data.setValue(f.getKey(),value,menu);}
        FillResponse.Builder response=new FillResponse.Builder().addDataset(data.build());
        // A pinned entry like a password manager's vault icon: Android keeps it while typing, the address chip is filtered away.
        if(vault!=null){
            RemoteViews vaultMenu=new RemoteViews(getPackageName(),android.R.layout.simple_list_item_1);vaultMenu.setTextViewText(android.R.id.text1,"QA vault");
            Dataset.Builder pinned=new Dataset.Builder();
            for(Map.Entry<AutofillId,String> f:fields.entrySet())pinned.setValue(f.getKey(),AutofillValue.forText(VALUES.get(f.getValue())),vaultMenu,vault);
            response.addDataset(pinned.build());
        }
        callback.onSuccess(response.build());
    }
    @Override public void onSaveRequest(SaveRequest request,SaveCallback callback){callback.onSuccess();}
    private void walk(AssistStructure.ViewNode node,Map<AutofillId,String> fields,List<AutofillId> secrets){
        int type=node.getInputType(),v=type&InputType.TYPE_MASK_VARIATION;
        boolean password=v==InputType.TYPE_TEXT_VARIATION_PASSWORD||v==InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD||v==InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD;
        String[] hints=node.getAutofillHints();
        if(!password&&hints!=null&&node.getAutofillId()!=null)for(String h:hints)if(VALUES.containsKey(h)&&!h.equals("password")){fields.put(node.getAutofillId(),h);break;}
        if(password&&hints!=null&&node.getAutofillId()!=null&&Arrays.asList(hints).contains("password"))secrets.add(node.getAutofillId());
        for(int i=0;i<node.getChildCount();i++)walk(node.getChildAt(i),fields,secrets);
    }
    /** The slice in the format androidx.autofill.inline v1 renders (title plus the required attribution action). */
    private android.service.autofill.InlinePresentation chip(InlinePresentationSpec spec,String title,boolean pinned){
        Slice.Builder slice=new Slice.Builder(Uri.parse("inline.slice"),new SliceSpec("androidx.autofill.inline.ui.version:v1",1));
        slice.addText(title,null,Collections.singletonList("inline_title"));
        PendingIntent attribution=PendingIntent.getActivity(this,0,new Intent(this,Fixture.class),PendingIntent.FLAG_IMMUTABLE);
        slice.addAction(attribution,new Slice.Builder(slice).addHints(Collections.singletonList("inline_attribution")).build(),null);
        return new android.service.autofill.InlinePresentation(slice.build(),spec,pinned);
    }
}

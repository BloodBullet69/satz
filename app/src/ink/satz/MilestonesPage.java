package ink.satz;

import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import static ink.satz.Style.*;
import ink.satz.keyboard.R;

/**
 * Settings page "Milestones": six strands, each a real number about one's typing with its stages on a ladder. A number
 * that is not there yet says so ("Not enough data yet"); nothing is invented. A complete strand wears a gold edge and
 * names what it unlocked for the keyboard. The two numbers kept only for this page (longest run, best pace) can be
 * deleted here.
 */
final class MilestonesPage {
    private final Settings a;private final SharedPreferences prefs;private final Runnable redraw;
    MilestonesPage(Settings a,SharedPreferences prefs,Runnable redraw){this.a=a;this.prefs=prefs;this.redraw=redraw;}

    private static final int[] DETAILS={R.string.milestone_written_detail,R.string.milestone_corrected_detail,R.string.milestone_learned_detail,
        R.string.milestone_accurate_detail,R.string.milestone_flow_detail,R.string.milestone_tempo_detail};
    private static final int[] UNITS={R.string.milestone_unit_words,R.string.milestone_unit_typos,R.string.milestone_unit_words,
        R.string.milestone_unit_percent,R.string.milestone_unit_words,R.string.milestone_unit_wpm};

    void build(Kit ui,LinearLayout body){
        Vault vault=Vault.get(a);Insights.EngineStats engine=Insights.source.engine(a);
        Long[] values=Milestones.values(a,vault,engine);
        ui.subtitle(body,a.getString(R.string.milestones_intro));
        for(Milestones.Strand s:Milestones.Strand.values())strand(ui,body,s,values[s.ordinal()],engine);
        LinearLayout erase=ui.settingsGroup(body);
        ui.destructiveRow(erase,a.getString(R.string.milestones_erase),()->ui.confirm(a.getString(R.string.milestones_erase_confirm),null,a.getString(R.string.settings_clear),true,
            ()->{vault.clear(Vault.BEST);redraw.run();},a.getString(android.R.string.cancel)));
        ui.privacyFooter(body,a.getString(R.string.milestones_footer));
    }

    private void strand(Kit ui,LinearLayout body,Milestones.Strand s,Long value,Insights.EngineStats engine){
        Theme t=ui.t;Milestones.State state=Milestones.state(s,value);int i=s.ordinal();
        LinearLayout card=ui.card(body);String name=a.getString(CharakterCard.STRAND_NAMES[i]);
        LinearLayout top=ui.line();top.setGravity(Gravity.BOTTOM);card.addView(top,Kit.fill());
        top.addView(ui.text(name,Type.SECTION_TITLE,t.textPrimary),new LinearLayout.LayoutParams(0,-2,1));
        String shown=null;
        if(state.known()){
            shown=Kit.number(value);TextView number=ui.text(shown,Type.METRIC_MEDIUM,t.textPrimary);top.addView(number);
            TextView unit=ui.text(a.getString(UNITS[i]),Type.LABEL,t.textSecondary);LinearLayout.LayoutParams up=new LinearLayout.LayoutParams(-2,-2);
            up.setMarginStart(ui.d(STACK_TIGHT*1.5f));up.bottomMargin=ui.d(MILESTONE_UNIT_DROP);top.addView(unit,up);
        }
        ui.add(card,ui.text(a.getString(DETAILS[i]),Type.BODY_SMALL,t.textSecondary),STACK_TIGHT);
        float[] progress=new float[s.stages.length];for(int k=0;k<progress.length;k++)progress[k]=state.progress(k);
        Charts.MilestoneLadder ladder=new Charts.MilestoneLadder(a,progress,state.reached,state.complete());ui.add(card,ladder,MILESTONE_LADDER_GAP);
        LinearLayout labels=ui.line();
        for(int k=0;k<s.stages.length;k++){
            TextView stage=ui.text(Kit.number(s.stages[k]),Type.DATA_SMALL,k<state.reached?t.textPrimary:t.textTertiary);stage.setGravity(Gravity.END);
            labels.addView(stage,new LinearLayout.LayoutParams(0,-2,1));
        }
        ui.add(card,labels,STACK_TIGHT*2);labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        String status;
        if(!state.known())status=a.getString(why(s,engine));
        else if(state.complete()){
            status=a.getString(R.string.milestone_unlocked,a.getString(CharakterCard.UNLOCK_NAMES[i]));
            GradientDrawable edge=new GradientDrawable();edge.setColor(t.surface);edge.setCornerRadius(ui.d(R_CARD));edge.setStroke(ui.d(MILESTONE_EDGE),t.warning);card.setBackground(edge);
        }else status=a.getString(R.string.milestone_next,Kit.number(state.next()-value));
        TextView line=ui.text(state.complete()?a.getString(R.string.milestone_complete)+". "+status:status,Type.LABEL,state.complete()?t.warning:t.textSecondary);ui.add(card,line,MILESTONE_STATUS_GAP);
        // One sentence for screen readers: name, number, stages reached, what comes next.
        card.setContentDescription(name+". "+a.getString(DETAILS[i])+". "+(shown==null?"":shown+" "+a.getString(UNITS[i])+". ")
            +state.reached+" / "+s.stages.length+". "+line.getText());
        card.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        for(int k=0;k<card.getChildCount();k++)card.getChildAt(k).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }
    /** Why a number is missing: learning off, Classic (the two new numbers), or simply too little so far. */
    private int why(Milestones.Strand s,Insights.EngineStats engine){
        if((s==Milestones.Strand.WRITTEN||s==Milestones.Strand.CORRECTED||s==Milestones.Strand.LEARNED)&&!prefs.getBoolean("learn",true))return R.string.milestone_off;
        if((s==Milestones.Strand.FLOW||s==Milestones.Strand.TEMPO)&&Charakter.level(prefs)==Charakter.CLASSIC)return R.string.milestone_flow_classic;
        if((s==Milestones.Strand.WRITTEN||s==Milestones.Strand.CORRECTED)&&engine==null)return R.string.storage_opening;
        return R.string.milestone_no_data;
    }
}

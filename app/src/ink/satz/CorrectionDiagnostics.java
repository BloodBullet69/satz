package ink.satz;

import java.util.ArrayList;
import java.util.LinkedHashMap;

/** One transient result shared by the IME and the diagnostics activity in this process. */
final class CorrectionDiagnostics {
    private static volatile Insights.CorrectionDecision last;

    private CorrectionDiagnostics() {}
    static Insights.CorrectionDecision latest(){return last;}
    // All changes originate on the UI thread. A visible diagnostic page can also be
    // adjacent to a password editor in split-screen, so erase its rendered result.
    static Runnable onClear;
    static void clear(){
        if(last==null)return;
        last=null;
        if(onClear!=null)onClear.run();
    }

    static void undo(String literal){
        Insights.CorrectionDecision d=last;
        if(d!=null&&d.applied&&d.input.equals(literal))
            last=new Insights.CorrectionDecision(d.input,d.candidates,false,"undone",d.millis,d.signals,d.at);
    }

    static void record(String literal,String fixed,boolean learned,SpaceCorrection.Trace trace,long start,String outcome){
        if(literal.length()>64){clear();return;}
        ArrayList<Insights.Candidate> candidates=new ArrayList<>(2);
        if(fixed!=null)add(candidates,fixed,trace.first);
        else if(trace.first!=null)add(candidates,trace.first.word,trace.first);
        if(trace.second!=null&&(candidates.isEmpty()||!trace.second.word.equalsIgnoreCase(candidates.get(0).word)))
            add(candidates,trace.second.word,trace.second);
        LinkedHashMap<String,String> signals=new LinkedHashMap<>();
        if(learned||trace.first!=null&&trace.first.practiceBoost)signals.put("personal-errors","evaluated");
        if(trace.first!=null&&trace.first.contextMass!=null)signals.put("context","evaluated");
        if(trace.first!=null&&trace.first.editLikelihood!=null)signals.put("fuzzy","evaluated");
        if(trace.reason==SpaceCorrection.Reason.TOUCH_ACCEPTED||trace.reason==SpaceCorrection.Reason.TOUCH_DECLINED||trace.reason==SpaceCorrection.Reason.UMLAUT_ACCEPTED
                ||trace.reason==SpaceCorrection.Reason.COMPOUND_ACCEPTED)signals.put("touch","evaluated");
        if(outcome==null){
            if(trace.reason==SpaceCorrection.Reason.NO_CANDIDATE)outcome="no-candidate";
            else if(trace.reason==SpaceCorrection.Reason.SCORE_DECLINED||trace.reason==SpaceCorrection.Reason.SHORT_CONTEXT_DECLINED
                    ||trace.reason==SpaceCorrection.Reason.TOUCH_DECLINED)
                outcome=candidates.isEmpty()?"no-candidate":"below-threshold";
            else outcome="literal-kept";
        }
        last=new Insights.CorrectionDecision(literal,candidates,"applied".equals(outcome),outcome,
            (System.nanoTime()-start)/1e6,signals,System.currentTimeMillis());
    }

    private static void add(ArrayList<Insights.Candidate> values,String word,SpaceCorrection.Candidate scored){
        float score=scored==null||scored.score==null||!word.equalsIgnoreCase(scored.word)?Float.NaN:scored.score.floatValue();
        values.add(new Insights.Candidate(word,score));
    }
}

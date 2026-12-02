package ink.satz;

import java.util.*;

/**
 * Desktop checks of stage 1 in the Predictor (personal_bench.py --checks): own words outside the lexicon reach the
 * strip, the writer's known typos do not, counted lexicon words rise, the strip without the memory stays the general
 * one, and a new view replaces the cached context. Since stage 2 also word pairs and sentence starts (stage2). Prints
 * one JSON object.
 */
public class PersonalChecks {
    static final Map<String,Boolean> checks=new LinkedHashMap<>();
    static void check(String name,boolean ok){checks.put(name,ok);if(!ok)System.err.println("FAILED "+name);}
    static int rank(List<String> strip,String word){for(int i=0;i<strip.size();i++)if(strip.get(i).equalsIgnoreCase(word))return i;return 99;}
    /** Stage 2 on a real WordMemory: word pairs and sentence starts reach the strip before the first letter, only after
     *  their cue, and go with the word when it is forgotten. */
    static void stage2(Predictor p)throws Exception{
        java.io.File file=java.io.File.createTempFile("checks",".v1");file.delete();
        PersonalReplay.Memory m=new PersonalReplay.Memory(file);m.lexicon(p::lexiconId);
        for(int i=0;i<8;i++){
            m.observe(WordMemory.START,"Servus",WordMemory.Origin.TYPED,WordMemory.Field.CHAT);
            m.observe("servus","kaktus",WordMemory.Origin.TYPED,WordMemory.Field.CHAT);
            m.observe("lieber","xandrovic",WordMemory.Origin.TYPED,WordMemory.Field.CHAT);
            m.observe(null,"heute",WordMemory.Origin.TYPED,WordMemory.Field.CHAT);
        }
        m.drain();WordMemory.View v=m.view();
        p.personal(null,null,false);p.context("servus","");List<String> plain=p.suggest("",true,false,false);
        check("knows_no_starts_without_memory",!p.knowsSentenceStarts());
        p.personal(v,Collections.emptySet(),true);p.context("servus","");List<String> after=p.suggest("",true,false,false);
        check("pair_before_first_letter",rank(after,"kaktus")<3&&rank(plain,"kaktus")>=3);
        check("pair_general_strip_unchanged",p.withGeneral(()->p.suggest("",true,false,false)).equals(plain));
        p.context("heute","");check("pair_only_after_its_cue",rank(p.suggest("",true,false,false),"kaktus")>=3);
        p.context("lieber","");check("own_word_after_its_cue",rank(p.suggest("",true,false,false),"xandrovic")<3);
        p.context("","");check("sentence_start_known",p.knowsSentenceStarts()&&rank(p.suggest("",true,false,false),"servus")<3);
        // At a sentence start only learned sentence starts, no general words, also not "is", "and".
        List<String> starts=p.suggest("",true,false,false);
        check("start_only_learned",!starts.isEmpty()&&starts.stream().allMatch(w->Predictor.norm(w).equals("servus")));
        p.sentenceStarts(false);p.context("","");List<String> off=p.suggest("",true,false,false);p.sentenceStarts(true);
        check("start_switch_off_no_filter",off.stream().anyMatch(w->!Predictor.norm(w).equals("servus")));
        m.forget("kaktus");m.drain();p.personal(m.view(),Collections.emptySet(),false);p.context("servus","");
        check("pair_forgotten_with_word",rank(p.suggest("",true,false,false),"kaktus")>=3&&rank(p.suggest("ka",true,false,false),"kaktus")>=3);
        m.clear();m.drain();p.personal(m.view(),Collections.emptySet(),false);p.context("","");
        check("no_starts_after_clear",!p.knowsSentenceStarts());
        file.delete();
    }
    public static void main(String[] args)throws Exception{
        try(Predictor p=new Predictor(new android.content.Context())){
            p.enableNeural(new android.content.Context());
            String history="ich habe heute mit";
            check("test_words_outside_lexicon",p.lexiconId("xandrovic")<0&&p.lexiconId("xandrovicz")<0&&p.lexiconId("kaktus")>=0);
            p.personal(null,null,false);p.context(history,"");
            List<String> none=p.suggest("xa",true,false,false),plainK=p.suggest("ka",true,false,false);
            WordMemory.View view=new WordMemory.View(new int[]{p.lexiconId("kaktus")},new float[]{400},new float[]{0},new String[]{"xandrovic","xandrovicz"},new String[]{"Xandrovic","xandrovicz"},new float[]{6,6},new float[]{0,0},new int[]{0,0},2000,0);
            p.personal(view,Collections.emptySet(),false);p.context(history,"");
            List<String> own=p.suggest("xa",true,false,false),ownK=p.suggest("ka",true,false,false);
            check("own_word_in_strip",own.contains("Xandrovic")&&!none.contains("Xandrovic"));
            check("counted_word_rises",rank(ownK,"kaktus")<rank(plainK,"kaktus"));
            p.personal(view,Collections.singleton("xandrovic"),false);p.context(history,"");
            List<String> blocked=p.suggest("xa",true,false,false);
            check("known_typo_not_shown",!blocked.contains("Xandrovic")&&blocked.contains("xandrovicz"));
            p.personal(view,Collections.emptySet(),true);p.context(history,"");
            List<String> general=p.withGeneral(()->p.suggest("ka",true,false,false));
            check("general_strip_without_memory",general.equals(plainK)&&p.suggest("ka",true,false,false).equals(ownK));
            p.personal(null,null,false);p.context(history,"");
            check("view_change_recomputes",p.suggest("ka",true,false,false).equals(plainK)&&p.suggest("xa",true,false,false).equals(none));
            // Short horizon: a word outside the lexicon typed once lately reaches the strip; without recent count it does not.
            WordMemory.View once=new WordMemory.View(new int[0],new float[0],new float[0],new String[]{"zwulpe"},new String[]{"zwulpe"},new float[]{0},new float[]{1},new int[]{3},2000,1800);
            WordMemory.View faded=new WordMemory.View(new int[0],new float[0],new float[0],new String[]{"zwulpe"},new String[]{"zwulpe"},new float[]{0},new float[]{0},new int[]{3},2000,1800);
            p.personal(once,Collections.emptySet(),false);p.context(history,"");boolean shown=p.suggest("zwu",true,false,false).contains("zwulpe");
            p.personal(faded,Collections.emptySet(),false);p.context(history,"");
            check("recent_word_in_strip",p.lexiconId("zwulpe")<0&&shown&&!p.suggest("zwu",true,false,false).contains("zwulpe"));
            p.personal(once,Collections.emptySet(),false);p.context(history,"");
            check("recent_word_three_letters",!p.suggest("zw",true,false,false).contains("zwulpe")&&!p.suggest("",true,false,false).contains("zwulpe"));
            // A new view on the same text applies the memory again without a new run of the model, with the same result.
            p.personal(view,Collections.emptySet(),false);p.context(history,"");List<String> again=p.suggest("ka",true,false,false);
            p.clear();p.context(history,"");
            check("view_change_same_as_full",again.equals(p.suggest("ka",true,false,false))&&again.equals(ownK));
            // An own word that is also in the text field keeps one slot.
            p.personal(view,Collections.emptySet(),false);p.context(history,"Xandrovic kommt morgen. Xandrovic und ich");
            List<String> both=p.suggest("xan",true,false,false);
            check("own_and_editor_word_once",both.stream().filter(w->w.equalsIgnoreCase("xandrovic")).count()==1);
            stage2(p);
        }
        StringBuilder out=new StringBuilder("{\"checks\":{");
        int i=0;for(Map.Entry<String,Boolean> e:checks.entrySet())out.append(i++==0?"":",").append('"').append(e.getKey()).append("\":").append(e.getValue());
        System.out.println(out.append("},\"passed\":").append(!checks.containsValue(false)).append('}'));
    }
}

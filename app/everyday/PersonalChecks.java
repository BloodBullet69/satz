package ink.satz;

import java.util.*;

/**
 * Desktop checks of stage 1 in the Predictor (personal_bench.py --checks): own words outside the lexicon reach the
 * strip, the writer's known typos do not, counted lexicon words rise, the strip without the memory stays the general
 * one, and a new view replaces the cached context. Prints one JSON object.
 */
public class PersonalChecks {
    static final Map<String,Boolean> checks=new LinkedHashMap<>();
    static void check(String name,boolean ok){checks.put(name,ok);if(!ok)System.err.println("FAILED "+name);}
    static int rank(List<String> strip,String word){for(int i=0;i<strip.size();i++)if(strip.get(i).equalsIgnoreCase(word))return i;return 99;}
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
        }
        StringBuilder out=new StringBuilder("{\"checks\":{");
        int i=0;for(Map.Entry<String,Boolean> e:checks.entrySet())out.append(i++==0?"":",").append('"').append(e.getKey()).append("\":").append(e.getValue());
        System.out.println(out.append("},\"passed\":").append(!checks.containsValue(false)).append('}'));
    }
}

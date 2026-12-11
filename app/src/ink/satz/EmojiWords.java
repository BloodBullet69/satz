package ink.satz;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Words that clearly name one emoji ("Pizza" 🍕, "Hund" 🐕, "rocket" 🚀), offered in the third place of the strip while the
 * word is typed (the maintainer's wish of 2026-12-10). Built from the emoji list Satz already carries (assets/emoji.tsv, Unicode CLDR 47
 * names, Unicode license): a thing, not a sign or a person, from the groups Animals & Nature, Food & Drink, Travel & Places,
 * Activities and Objects, whose English or German name is one word that no other emoji shares, gives that word.
 * Words that mean something else as often (verbs, people, German-English look-alikes such as "elf", "Hut", "Rat") are left
 * out, a few everyday words from the CLDR keywords are added. Nothing is learned or kept.
 */
final class EmojiWords {
    private EmojiWords(){}
    /** Names that are also everyday words with another meaning, or plain people words that would show on every sentence. */
    static final Set<String> LEFT_OUT=new HashSet<>(Arrays.asList(
        // English
        "man","woman","person","child","boy","girl","cook","judge","guard","mate","fly","bug","cricket","seal","bat","ram","ring",
        "watch","rock","wood","seat","station","cooking","hole","collision","foggy","construction","thread","knot","wing","sake",
        "rat","hut","bear","duck","train","ship","mouse","fee","elf","kind","ox","ewe","jar","briefs","speedboat","dizzy",
        // German
        "mann","frau","junge","mädchen","kind","stillen","ungeheuer","koch","taube","krebs","grille","hahn","schlange","wache",
        "ärger","loch","zusammenstoß","person","elf","fee","schlafen","laub","widder","glücksklee",
        // Things whose word means something else as often (review of PR #350)
        "beleg","leiter","link","label","etikett","key","ice","tor","pik","karo","kreuz","bank","schloss","zug","blasen","slip",
        "clutch","pickel","haken","korb","faden","knoten","pick","hook","drum","coat","dress","pen","memo","scroll","ledger","pager",
        "chains","bubbles","urne","crane","kran","seat","sitzplatz","welle","wind","creme","trackball","pagemarker","placard"));
    /** Groups of things: no signs (✖️ for "mal", 🚺 for "Damen"), no people or body parts, no faces. */
    static final Set<String> GROUPS=new HashSet<>(Arrays.asList("Animals & Nature","Food & Drink","Travel & Places","Activities","Objects"));
    /** Everyday words whose emoji has a longer name; each is a keyword of that emoji in CLDR 47. */
    static final String[][] ADDED={{"herz","❤️"},{"heart","❤️"},{"love","❤️"},{"haha","😂"},{"lol","😂"},
        {"danke","🙏"},{"thanks","🙏"},{"geburtstag","🎂"},{"birthday","🎂"},{"party","🎉"},{"kaffee","☕"},{"coffee","☕"},
        {"bier","🍺"},{"beer","🍺"},{"wein","🍷"},{"wine","🍷"}};

    /** Word (lower case) to emoji, from the rows of emoji.tsv: glyph, English name, keywords, group, German name. */
    static Map<String,String> read(InputStream in)throws IOException{
        Map<String,String> en=new HashMap<>(),de=new HashMap<>();Set<String> twiceEn=new HashSet<>(),twiceDe=new HashSet<>();
        try(BufferedReader r=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))){
            for(String line;(line=r.readLine())!=null;){
                String[] row=line.split("\t",-1);if(row.length<5)continue;
                if(row[1].contains("skin tone")||!GROUPS.contains(row[3]))continue;
                name(en,twiceEn,row[1],row[0]);name(de,twiceDe,row[4],row[0]);
            }
        }
        Map<String,String> out=new HashMap<>();Set<String> clash=new HashSet<>();
        for(Map<String,String> m:Arrays.asList(en,de))for(Map.Entry<String,String> e:m.entrySet()){
            String had=out.putIfAbsent(e.getKey(),e.getValue());if(had!=null&&!had.equals(e.getValue()))clash.add(e.getKey());
        }
        for(String w:clash)out.remove(w);
        for(String w:LEFT_OUT)out.remove(w);
        for(String[] a:ADDED)out.put(a[0],a[1]);
        return out;
    }
    private static void name(Map<String,String> m,Set<String> twice,String name,String glyph){
        if(name.isEmpty()||name.indexOf(' ')>=0||name.indexOf('(')>=0||name.indexOf('/')>=0||name.chars().anyMatch(Character::isDigit))return;
        String w=name.toLowerCase(Locale.ROOT);if(w.length()<2)return;
        if(twice.contains(w))return;
        if(m.containsKey(w)){m.remove(w);twice.add(w);return;}
        m.put(w,glyph);
    }
}

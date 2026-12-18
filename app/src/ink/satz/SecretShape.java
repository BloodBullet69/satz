package ink.satz;

import java.util.regex.Pattern;

/**
 * Secrets that must never be learned (plan F3, 16.12.2026): an IBAN, a card number, a key or token. Only shapes with a hard
 * structure count (a check digit, a fixed prefix, a long run of mixed letters and digits); no guess about whether an ordinary
 * word "looks like a password". The check only ever makes learning stricter: what it flags is not learned, nothing else
 * changes. It keeps nothing and logs nothing. Measured in app/everyday/secret_bench.py against the whole lexicon.
 */
final class SecretShape {
    private SecretShape(){}
    private static final Pattern IBAN=Pattern.compile("[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}");
    private static final Pattern CARD=Pattern.compile("[2-6][0-9]{12,18}");
    private static final Pattern JWT=Pattern.compile("eyJ[A-Za-z0-9_\\-]{8,}\\.[A-Za-z0-9_\\-]{8,}\\.[A-Za-z0-9_\\-]*");
    /** Prefixes of keys that services hand out (Stripe, OpenAI and Anthropic, GitHub, GitLab, Slack, AWS, Google). */
    private static final Pattern KEY=Pattern.compile("(?:(?:sk|pk|rk)_(?:live|test)_[A-Za-z0-9]{16,}|sk-[A-Za-z0-9_\\-]{20,}|gh[pousr]_[A-Za-z0-9]{30,}"
        +"|github_pat_[A-Za-z0-9_]{30,}|glpat-[A-Za-z0-9_\\-]{20,}|xox[abprs]-[A-Za-z0-9\\-]{10,}|AKIA[0-9A-Z]{16}|AIza[0-9A-Za-z_\\-]{35})");
    private static final Pattern HEX=Pattern.compile("[0-9a-fA-F]{32,}");
    private static final Pattern TOKEN=Pattern.compile("[A-Za-z0-9+/=_\\-]{20,}");
    /** Where a web address or an entry is cut into pieces that are each checked on their own. */
    /** An IBAN inside longer text as it is printed: capitals, groups of four split by single spaces. */
    private static final Pattern IBAN_IN=Pattern.compile("(?<![A-Za-z0-9])[A-Z]{2}[0-9]{2}(?: ?[A-Z0-9]{4}){2,7}(?: ?[A-Z0-9]{1,3})?(?![A-Za-z0-9])");
    /** A card number inside longer text: all digits, or in its printed groups (4-4-4-4 up to 4-4-4-4-3, Amex 4-6-5) with one
     *  kind of separator; other digit groups (phone numbers, order numbers) are not tried. */
    private static final Pattern CARD_IN=Pattern.compile("(?<![0-9])(?:[2-6][0-9]{12,18}|[2-6][0-9]{3}([ \\-])[0-9]{4}\\1[0-9]{4}\\1[0-9]{1,4}(?:\\1[0-9]{1,3})?|3[47][0-9]{2}([ \\-])[0-9]{6}\\2[0-9]{5})(?![0-9])");
    private static final Pattern CUT=Pattern.compile("[\\s/?&=#:;,.@]+");

    /** One learned word, as the word learners take it (letters, apostrophes, hyphens): a long run of letters in random case. */
    static boolean word(String w){return w!=null&&(piece(w)||soup(w));}

    /**
     * A whole entry (a name, an address, a web address): flagged if it holds an IBAN or a card number, spaces and hyphens
     * inside them allowed, or if any of its pieces is a key, a token or a long hex string.
     */
    static boolean entry(String t){
        if(t==null)return false;
        if(JWT.matcher(t).find())return true;
        String compact=t.replaceAll("[\\s\\-]","");
        for(String run:compact.split("[^A-Za-z0-9]+"))if(iban(run.toUpperCase(java.util.Locale.ROOT))||card(run))return true;
        for(java.util.regex.Matcher m=IBAN_IN.matcher(t);m.find();)if(iban(m.group().replace(" ","")))return true;
        for(java.util.regex.Matcher m=CARD_IN.matcher(t);m.find();)if(card(m.group().replaceAll("[ \\-]","")))return true;
        for(String p:CUT.split(t))if(piece(p)||soup(p))return true;
        return false;
    }

    /** A piece without separators: IBAN, card, key prefix, hex of 32 or more, or a token of 20 or more mixed characters. */
    static boolean piece(String p){
        if(p.length()<13)return false;
        if(KEY.matcher(p).matches()||iban(p)||card(p))return true;
        if(HEX.matcher(p).matches())return has(p,Character::isDigit)&&has(p,Character::isLetter);
        if(TOKEN.matcher(p).matches())return has(p,Character::isDigit)&&has(p,Character::isUpperCase)&&has(p,Character::isLowerCase)&&switches(p)*3>=p.length();
        return false;
    }
    /** Letters only, at least 16, upper and lower case mixed as by chance: at least four capitals after the first letter, a
     *  change of case at at least two of five places, two capitals in a row somewhere and a small letter standing alone
     *  between capitals. Words in camel case (PowerPoint, iPhoneProMaxUltraPlusEdition) never have the last two. */
    static boolean soup(String p){
        int n=p.length();if(n<16)return false;
        int inner=0;boolean pair=false,lone=false;
        for(int i=0;i<n;i++){char c=p.charAt(i);if(c>127||!Character.isLetter(c))return false;boolean up=Character.isUpperCase(c);
            if(i>0&&up)inner++;if(i>0&&up&&Character.isUpperCase(p.charAt(i-1)))pair=true;
            if(!up&&(i==0||Character.isUpperCase(p.charAt(i-1)))&&(i==n-1||Character.isUpperCase(p.charAt(i+1))))lone=true;}
        return inner>=4&&pair&&lone&&switches(p)*5>=n*2;
    }
    /** How often the kind of character (digit, capital, small letter, other) changes from one to the next. */
    private static int switches(String p){
        int s=0;for(int i=1;i<p.length();i++)if(kind(p.charAt(i))!=kind(p.charAt(i-1)))s++;return s;
    }
    private static int kind(char c){return Character.isDigit(c)?0:Character.isUpperCase(c)?1:Character.isLowerCase(c)?2:3;}
    private static boolean has(String p,java.util.function.IntPredicate test){return p.chars().anyMatch(test);}
    static boolean iban(String p){
        if(!IBAN.matcher(p).matches())return false;
        String r=p.substring(4)+p.substring(0,4);int mod=0;
        for(int i=0;i<r.length();i++){char c=r.charAt(i);int v=c<='9'?c-'0':c-'A'+10;mod=(v>9?mod*100+v:mod*10+v)%97;}
        return mod==1;
    }
    static boolean card(String p){
        if(!CARD.matcher(p).matches())return false;
        int sum=0;boolean twice=false;
        for(int i=p.length()-1;i>=0;i--){int d=p.charAt(i)-'0';if(twice){d*=2;if(d>9)d-=9;}sum+=d;twice=!twice;}
        return sum%10==0;
    }
}

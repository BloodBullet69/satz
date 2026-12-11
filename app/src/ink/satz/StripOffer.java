package ink.satz;

import java.time.LocalDate;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An offer in the suggestion strip that is not a word: the date a word like "morgen" or "Freitag" names (#322). Only offered,
 * never written without a tap (maintainer's decision of 2026-12-09). Works on the text before the cursor alone, keeps nothing.
 */
final class StripOffer {
    enum Kind{DATE,CALC}
    final Kind kind;
    /** What the strip shows. */
    final String label;
    /** Characters before the cursor the tap takes away, then the text it writes in their place. */
    final int remove;final String insert;
    StripOffer(Kind kind,String label,int remove,String insert){this.kind=kind;this.label=label;this.remove=remove;this.insert=insert;}
    @Override public String toString(){return kind+" "+label+" -"+remove+" +"+insert;}

    // ---- Dates (#322) ----

    private static final String[] DE_DAYS={"montag","dienstag","mittwoch","donnerstag","freitag","samstag","sonntag"};
    private static final String[] EN_DAYS={"monday","tuesday","wednesday","thursday","friday","saturday","sunday"};
    private static final String[] DE_SHORT={"Mo.","Di.","Mi.","Do.","Fr.","Sa.","So."};
    private static final String[] EN_SHORT={"Mon","Tue","Wed","Thu","Fri","Sat","Sun"};
    private static final String[] EN_MONTHS={"Jan","Feb","Mar","Apr","May","Jun","Jul","Aug","Sep","Oct","Nov","Dec"};
    /** The word right before the cursor, ended by one space, and what stands before it. */
    private static final Pattern LAST_WORD=Pattern.compile("(?:^|(.*?[^\\p{L}\\p{N}]))(\\p{L}+) $",Pattern.DOTALL);
    private static final Pattern WORD_BEFORE=Pattern.compile("(\\p{L}+)\\s*$");
    private static final Pattern SENTENCE_START=Pattern.compile("(?:^|[.!?\\n…]\\s*)$");
    /** Words before a weekday that mean a day already gone or every such day: no date then. */
    private static final java.util.Set<String> NOT_COMING=new java.util.HashSet<>(java.util.Arrays.asList(
        "letzten","letzte","letzter","vergangenen","vergangene","vorigen","vorige","jeden","jede","last","every","each","previous"));

    /** Words before "morgen" that make it the morning. */
    private static final java.util.Set<String> MORNING=new java.util.HashSet<>(java.util.Arrays.asList(
        "heute","gestern","vorgestern","jeden","jede","diesen","am","früh","guten","schönen","nächsten","morgen"));
    /**
     * The date the word just finished before the cursor names, or null. "heute", "morgen", "übermorgen" (and "today",
     * "tomorrow") count from today; a weekday is the next such day after today, a week ahead when it is today's.
     * A capital "Morgen" or "Heute" inside a sentence is the noun ("Guten Morgen") and offers nothing.
     */
    static StripOffer date(CharSequence textBefore,LocalDate today){
        if(textBefore==null||textBefore.length()==0||textBefore.length()>256)return null;
        Matcher m=LAST_WORD.matcher(textBefore);if(!m.matches())return null;
        String lead=m.group(1)==null?"":m.group(1),word=m.group(2),low=word.toLowerCase(Locale.ROOT);
        boolean german;int ahead=-1;
        switch(low){
            case "heute":ahead=0;german=true;break;case "morgen":ahead=1;german=true;break;case "übermorgen":ahead=2;german=true;break;
            case "today":ahead=0;german=false;break;case "tomorrow":ahead=1;german=false;break;
            default:{
                int d=index(DE_DAYS,low);german=d>=0;if(d<0)d=index(EN_DAYS,low);if(d<0)return null;
                Matcher before=WORD_BEFORE.matcher(lead);if(before.find()&&NOT_COMING.contains(before.group(1).toLowerCase(Locale.ROOT)))return null;
                int now=today.getDayOfWeek().getValue()-1;ahead=(d-now+7)%7;if(ahead==0)ahead=7;
            }
        }
        boolean weekday=index(german?DE_DAYS:EN_DAYS,low)>=0;
        // "heute morgen", "jeden Morgen", "am Morgen": the morning, not tomorrow.
        if(low.equals("morgen")){Matcher before=WORD_BEFORE.matcher(lead);if(before.find()&&MORNING.contains(before.group(1).toLowerCase(Locale.ROOT)))return null;}
        // German nouns are capitalized: inside a sentence "Morgen" is the morning, "Heute" the present.
        if(german&&!weekday&&Character.isUpperCase(word.charAt(0))&&!SENTENCE_START.matcher(lead).find())return null;
        LocalDate day=today.plusDays(ahead);
        return new StripOffer(Kind.DATE,dateLabel(day,german),1,dateText(day,german,weekday));
    }
    /** "Fr., 11.12." or "Fri, Dec 11". */
    static String dateLabel(LocalDate day,boolean german){
        int w=day.getDayOfWeek().getValue()-1;
        return german?DE_SHORT[w]+", "+day.getDayOfMonth()+"."+day.getMonthValue()+".":EN_SHORT[w]+", "+EN_MONTHS[day.getMonthValue()-1]+" "+day.getDayOfMonth();
    }
    /** Written after the word and its space: the date alone after a weekday ("Freitag, 11.12."), with the weekday after a
     *  relative word ("morgen (Fr., 11.12.)"). Replaces the space the word ended with and brings its own. */
    static String dateText(LocalDate day,boolean german,boolean weekday){
        String date=german?day.getDayOfMonth()+"."+day.getMonthValue()+".":EN_MONTHS[day.getMonthValue()-1]+" "+day.getDayOfMonth();
        return weekday?", "+date+" ":" ("+dateLabel(day,german)+") ";
    }
    private static int index(String[] list,String w){for(int i=0;i<list.length;i++)if(list[i].equals(w))return i;return -1;}

    // ---- Calculator and units (#321) ----

    private static final Pattern SUM=Pattern.compile("(?:^|.*?[^0-9.,+\\-−*/×÷x^%() ])([0-9.,+\\-−*/×÷x^%() ]*[0-9)%][ ]?)=( ?)$",Pattern.DOTALL);
    private static final String NUM="([+\\-−]?[0-9][0-9.,]*)";
    /** Numbers joined by two hyphens without spaces: a date ("2024-12-10"), not a sum. "10-3=" stays a difference. */
    /** A day and month at the end, as the date offer writes it ("16.12."). */
    private static final Pattern DAY_MONTH=Pattern.compile("(?:^|[^0-9.])[0-9]{1,2}\\.[0-9]{1,2}\\.$");
    private static final Pattern RANGE=Pattern.compile("[0-9]+-[0-9]+-[0-9]+");
    private static final Pattern CONVERT=Pattern.compile("(?:^|.*?[^\\p{L}\\p{N}.,])"+NUM+" ?([\\p{L}°/]+)( +(?:in|to|into|nach) +)([\\p{L}°/]+)$",Pattern.DOTALL|Pattern.UNICODE_CASE|Pattern.CASE_INSENSITIVE);

    /**
     * The result of a sum ended with "=" ("12*7=", "1,5 x 4 ="), or of a conversion "5 km in mi", or null. Only these clear
     * forms: a date or a phone number never ends with "=" and has no unit. The tap writes the result after "=" or puts
     * "= result" in place of "in mi". Decimal comma or point as written, else as the language writes it; no currencies.
     */
    static StripOffer calc(CharSequence textBefore,boolean german){
        if(textBefore==null||textBefore.length()==0||textBefore.length()>256)return null;
        String t=textBefore.toString();
        Matcher m=SUM.matcher(t);
        if(m.matches()){
            String sum=m.group(1).trim();if(sum.isEmpty())return null;
            // A date ("2024-12-10") is no sum.
            if(RANGE.matcher(sum).find())return null;
            Parser p=new Parser(sum,german);Double r=p.sum();
            // A date before the sum that is no part of it ("morgen (Sa., 12.12.) 3+4=", ", 16.12. 3+4=", #359): the sum after it,
            // and only after a closing bracket or a day and month. Never after a digit: "1 000 * 2" or "Tel 0170 5*3" are no
            // place to cut (review of #361); in doubt no offer.
            for(int i=2;i<sum.length()&&(r==null||!p.operator);i++){
                if(sum.charAt(i-1)!=' ')continue;String lead=sum.substring(0,i-1).trim();
                // Only a date: "16.12." or one in brackets "(Sa., 12.12.)"; a bracket of the sum itself ("2*(3+4) (5+6)") is no
                // place to cut (review of #361).
                String date=lead.endsWith(")")?lead.substring(0,lead.length()-1).trim():lead;
                if(!DAY_MONTH.matcher(date).find())continue;String part=sum.substring(i).trim();
                if(part.isEmpty()||!(Character.isDigit(part.charAt(0))||part.charAt(0)=='('))continue;
                p=new Parser(part,german);r=p.sum();
            }
            if(r==null||!p.operator||Math.abs(r)>=1e15)return null;
            String text=number(r,p.comma(german));
            // "12*7=" gets "84", "12 * 7 =" gets " 84", "12*7= " gets "84".
            boolean spaced=m.group(2).isEmpty()&&m.group(1).endsWith(" ");
            return new StripOffer(Kind.CALC,"= "+text,0,(spaced?" ":"")+text);
        }
        Matcher c=CONVERT.matcher(t);if(!c.matches())return null;
        // "3-5 km": a range, so not 5 km alone.
        int at=c.start(1);if(at>=2&&(t.charAt(at-1)=='-'||t.charAt(at-1)=='–')&&Character.isDigit(t.charAt(at-2)))return null;
        if(at>=1&&Character.isDigit(t.charAt(at-1)))return null;
        Unit from=Unit.of(c.group(2)),to=Unit.of(c.group(4));if(from==null||to==null||from.kind!=to.kind||from==to)return null;
        Parser p=new Parser(c.group(1),german);Double v=p.sum();if(v==null||p.operator)return null;
        double r=to.from(from.to(v));
        String shown=to.shown(c.group(4)),text=rounded(r,p.comma(german))+" "+shown;
        return new StripOffer(Kind.CALC,text,c.group(3).length()+c.group(4).length(),(c.group(3).startsWith(" ")?" ":"")+"= "+text);
    }
    /** A result with up to ten significant digits and no grouping, so "1.234" never reads two ways. */
    static String number(double r,boolean comma){
        java.math.BigDecimal b=new java.math.BigDecimal(r).round(new java.math.MathContext(10)).stripTrailingZeros();
        if(b.scale()<0)b=b.setScale(0);String s=b.toPlainString();if(s.equals("-0"))s="0";
        return comma?s.replace('.',','):s;
    }
    /** A converted value: two decimals from 1 on, three significant digits below. */
    static String rounded(double r,boolean comma){
        java.math.BigDecimal b=new java.math.BigDecimal(r);
        b=Math.abs(r)>=1?b.setScale(2,java.math.RoundingMode.HALF_UP):b.round(new java.math.MathContext(3));
        b=b.stripTrailingZeros();if(b.scale()<0)b=b.setScale(0);String s=b.toPlainString();if(s.equals("-0"))s="0";
        return comma?s.replace('.',','):s;
    }

    /** Arithmetic on + − * / ^, brackets, a % after a number, and the decimal mark as the writer uses it. */
    static final class Parser {
        private final String s;private final boolean german;private int at;boolean operator;private Boolean commaSeen;
        Parser(String s,boolean german){this.s=s.replace('−','-').replace('×','*').replace('÷','/');this.german=german;}
        boolean comma(boolean german){return commaSeen!=null?commaSeen:german;}
        Double sum(){try{double v=add();skip();if(at!=s.length()||Double.isNaN(v)||Double.isInfinite(v))return null;return v;}catch(IllegalArgumentException e){return null;}}
        private void skip(){while(at<s.length()&&s.charAt(at)==' ')at++;}
        private boolean eat(char c){skip();if(at<s.length()&&s.charAt(at)==c){at++;return true;}return false;}
        private double add(){double v=mul();while(true){if(eat('+')){operator=true;v+=mul();}else if(eat('-')){operator=true;v-=mul();}else return v;}}
        private double mul(){double v=pow();while(true){
            if(eat('*')){operator=true;v*=pow();}
            else if(eat('/')){operator=true;double d=pow();if(d==0)throw new IllegalArgumentException();v/=d;}
            // "3x4" and "3 x 4": an x only between numbers.
            else if(at>0&&eat('x')){operator=true;v*=pow();}
            else return v;}}
        private double pow(){double v=unary();if(eat('^')){operator=true;double e=pow();if(Math.abs(e)>64)throw new IllegalArgumentException();v=Math.pow(v,e);}return v;}
        private double unary(){if(eat('-'))return -unary();if(eat('+'))return unary();return postfix();}
        private double postfix(){double v=atom();if(eat('%')){operator=true;v/=100;}return v;}
        private double atom(){
            if(eat('(')){double v=add();if(!eat(')'))throw new IllegalArgumentException();return v;}
            skip();int start=at;while(at<s.length()&&("0123456789.,".indexOf(s.charAt(at))>=0))at++;
            if(start==at)throw new IllegalArgumentException();
            return value(s.substring(start,at));
        }
        /** Both marks: the last one is the decimal mark. One kind several times: grouping. One mark once: decimal, unless three
         *  digits follow the language's grouping mark ("1.500" in German, "1,500" in English). */
        private double value(String n){
            if(!Character.isDigit(n.charAt(n.length()-1)))throw new IllegalArgumentException();
            int dots=count(n,'.'),commas=count(n,',');char decimal=0;
            if(dots>0&&commas>0)decimal=n.lastIndexOf('.')>n.lastIndexOf(',')?'.':',';
            else if(dots==1||commas==1){
                char mark=dots==1?'.':',';int after=n.length()-1-n.indexOf(mark);
                boolean grouping=after==3&&(mark=='.'?german:!german);
                if(!grouping)decimal=mark;
            }
            // Each grouping mark is followed by three digits: "1.500,25" yes, "1,5.2" no.
            String whole=decimal==0?n:n.substring(0,n.lastIndexOf(decimal));
            for(int i=0;i<whole.length();i++)if(!Character.isDigit(whole.charAt(i))&&(i+4<=whole.length()?!whole.substring(i+1,i+4).chars().allMatch(Character::isDigit)||i+4<whole.length()&&Character.isDigit(whole.charAt(i+4)):true))throw new IllegalArgumentException();
            if(decimal!=0){if(commaSeen!=null&&commaSeen!=(decimal==','))throw new IllegalArgumentException();commaSeen=decimal==',';}
            StringBuilder b=new StringBuilder();
            for(char ch:n.toCharArray())if(Character.isDigit(ch))b.append(ch);else if(ch==decimal)b.append('.');
            else if(decimal!=0&&n.indexOf(ch)>n.lastIndexOf(decimal))throw new IllegalArgumentException();
            if(b.length()>15)throw new IllegalArgumentException();
            return Double.parseDouble(b.toString());
        }
        private static int count(String n,char c){int k=0;for(char x:n.toCharArray())if(x==c)k++;return k;}
    }

    /** Units the strip converts between; a German "Pfund" (500 g) and currencies are left out on purpose. */
    enum Unit {
        MM(0,.001,"mm"),CM(0,.01,"cm"),M(0,1,"m"),KM(0,1000,"km"),INCH(0,.0254,"inch","inches","zoll"),FT(0,.3048,"ft","feet","foot","fuß"),
        YD(0,.9144,"yd","yard","yards"),MI(0,1609.344,"mi","mile","miles","meile","meilen"),
        MG(1,.001,"mg"),G(1,1,"g"),KG(1,1000,"kg"),T(1,1e6,"t","tonne","tonnen","tonnes"),LB(1,453.59237,"lb","lbs","pound","pounds"),
        OZ(1,28.349523125,"oz","ounce","ounces","unze","unzen"),
        ML(2,.001,"ml"),CL(2,.01,"cl"),DL(2,.1,"dl"),L(2,1,"l","liter","litre","liters","litres"),GAL(2,3.785411784,"gal","gallon","gallons"),
        KMH(3,1/3.6,"km/h","kmh","kph"),MPH(3,.44704,"mph"),MS(3,1,"m/s"),KN(3,.514444,"kn","knoten","knots"),
        C(4,0,"°c","c","celsius"),F(4,0,"°f","f","fahrenheit"),K(4,0,"k","kelvin");
        final int kind;final double factor;final String[] names;
        Unit(int kind,double factor,String...names){this.kind=kind;this.factor=factor;this.names=names;}
        static Unit of(String w){String l=w.toLowerCase(Locale.ROOT);for(Unit u:values())for(String n:u.names)if(n.equals(l))return u;return null;}
        /** To the base of its kind: metre, gram, litre, metre per second, kelvin. */
        double to(double v){if(this==C)return v+273.15;if(this==F)return (v-32)*5/9+273.15;return v*(kind==4?1:factor);}
        double from(double base){if(this==C)return base-273.15;if(this==F)return (base-273.15)*9/5+32;return base/(kind==4?1:factor);}
        String shown(String typed){return this==C?"°C":this==F?"°F":this==K?"K":typed;}
    }
}

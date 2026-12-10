package ink.satz;

import android.text.InputType;
import java.util.*;

/**
 * Which profile value a form field asks for, read only from how the field describes itself: Android autofill hints, the HTML
 * autocomplete and type attributes, the input type and its words (hint text, view id, HTML name, id and label). Never from
 * what the field contains. Password, one-time code and card fields are SECRET and never filled; anything unclear stays empty.
 * A slot read from words alone is not sure: the service offers it only in the field that has the focus, never fills it as part
 * of the rest of the form (independent review of the autofill service: words alone misread fields like "Firmenname" or "Name on card").
 */
final class ProfileFields {
    enum Slot { GIVEN, MIDDLE, FAMILY, NAME, COMPANY, STREET, HOUSE, EXTRA, POSTAL, CITY, POSTAL_CITY, FAMILY_GIVEN, COUNTRY, EMAIL, PHONE, SECRET }
    private ProfileFields(){}
    /** A slot and whether it is sure: from an autofill hint, autocomplete, the field's own type or the browser's prediction. */
    static final class Match {
        final Slot slot;final boolean sure;
        Match(Slot slot,boolean sure){this.slot=slot;this.sure=sure;}
    }
    private static final Match NONE=new Match(null,true);

    private static final Map<String,Slot> HINTS=new HashMap<>();
    /** Known hints that name something else (region, name prefix, birthday): the field stays empty, whatever its words say. */
    private static final Set<String> OTHER=new HashSet<>(Arrays.asList(
        "postaladdressregion","address-level1","address-level3","address-level4","postaladdressextendedpostalcode","personmiddleinitial",
        "personnameprefix","personnamesuffix","honorific-prefix","honorific-suffix","nickname","sex","gender","bday",
        "bday-day","bday-month","bday-year","birthdategeneric","birthdateday","birthdatemonth","birthdateyear","transaction-amount",
        "transaction-currency","language","photo","url","impp","tel-country-code","tel-area-code","tel-local","tel-local-prefix","tel-local-suffix",
        "tel-extension","phonecountrycode","username","newusername"));
    /** Parts of an autocomplete value that only say which address is meant. */
    private static final Set<String> SCOPE=new HashSet<>(Arrays.asList("shipping","billing","home","work","mobile","fax","pager","webauthn"));
    static{
        for(String h:new String[]{"emailaddress","email"})HINTS.put(h,Slot.EMAIL);
        for(String h:new String[]{"phone","phonenumber","phonenational","phonenumberdevice","tel","tel-national","tel-local"})HINTS.put(h,Slot.PHONE);
        for(String h:new String[]{"postalcode","postal-code"})HINTS.put(h,Slot.POSTAL);
        for(String h:new String[]{"name","personname"})HINTS.put(h,Slot.NAME);
        for(String h:new String[]{"persongivenname","given-name"})HINTS.put(h,Slot.GIVEN);
        for(String h:new String[]{"personfamilyname","family-name"})HINTS.put(h,Slot.FAMILY);
        for(String h:new String[]{"personmiddlename","additional-name"})HINTS.put(h,Slot.MIDDLE);
        for(String h:new String[]{"postaladdressstreetaddress","street-address","address-line1","postaladdress"})HINTS.put(h,Slot.STREET);
        for(String h:new String[]{"address-line2","address-line3","postaladdressextendedaddress","postaladdressapartment"})HINTS.put(h,Slot.EXTRA);
        for(String h:new String[]{"postaladdresslocality","address-level2"})HINTS.put(h,Slot.CITY);
        for(String h:new String[]{"postaladdresscountry","country","country-name"})HINTS.put(h,Slot.COUNTRY);
        HINTS.put("organization",Slot.COMPANY);
        for(String h:new String[]{"password","newpassword","current-password","new-password","one-time-code","smsotpcode","otp"})HINTS.put(h,Slot.SECRET);
    }

    /**
     * The slot of one field, or null when it is none of the profile's fields. hints are the Android autofill hints (may be null),
     * htmlType and autocomplete the HTML attributes of a web field (may be null), words everything else the field says about itself.
     */
    static Slot classify(String[] hints,String htmlType,String autocomplete,int inputType,String... words){
        return match(hints,htmlType,autocomplete,null,inputType,words).slot;
    }
    /** As classify, with the browser's own prediction for the field (Chrome's ADDRESS_HOME_ZIP, NAME_FIRST; may be null). */
    static Match match(String[] hints,String htmlType,String autocomplete,String prediction,int inputType,String... words){
        int cls=inputType&InputType.TYPE_MASK_CLASS,v=inputType&InputType.TYPE_MASK_VARIATION;
        String type=htmlType==null?"":htmlType.toLowerCase(Locale.ROOT);
        boolean email=type.equals("email")||cls==InputType.TYPE_CLASS_TEXT&&(v==InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS||v==InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS);
        boolean phone=type.equals("tel")||cls==InputType.TYPE_CLASS_PHONE;
        if(type.equals("password")||cls==InputType.TYPE_CLASS_TEXT&&(v==InputType.TYPE_TEXT_VARIATION_PASSWORD||v==InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            ||v==InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)||cls==InputType.TYPE_CLASS_NUMBER&&v==InputType.TYPE_NUMBER_VARIATION_PASSWORD)return new Match(Slot.SECRET,true);
        if(Arrays.asList("hidden","checkbox","radio","submit","button","reset","file","image","date","month","week","time","datetime-local","range","color","search").contains(type))return NONE;
        List<String> said=new ArrayList<>();
        List<String> given=new ArrayList<>();
        if(hints!=null)given.addAll(Arrays.asList(hints));
        if(autocomplete!=null)for(String part:autocomplete.trim().split("\\s+"))if(!part.startsWith("section-")&&!SCOPE.contains(part.toLowerCase(Locale.ROOT)))given.add(part);
        // Secrets win over everything the field says about itself.
        for(String h:given){String k=h.toLowerCase(Locale.ROOT);
            if(HINTS.get(k)==Slot.SECRET||k.startsWith("creditcard")||k.startsWith("cc-")||k.contains("otp")||k.contains("one-time"))return new Match(Slot.SECRET,true);}
        for(String w:words)if(w!=null)said.add(w);
        List<String> predicted=prediction==null?Collections.emptyList():Collections.singletonList(prediction);
        if(secret(said)||secret(predicted))return new Match(Slot.SECRET,true);
        for(String h:given){
            String k=h.toLowerCase(Locale.ROOT);
            if(k.equals("off")||k.equals("on")||k.isEmpty())continue;
            if(k.equals("username")||k.equals("newusername"))return email?new Match(Slot.EMAIL,true):NONE;
            Slot s=HINTS.get(k);if(s!=null)return new Match(s,true);
            if(OTHER.contains(k))return NONE;
            said.add(h);
        }
        if(email)return new Match(Slot.EMAIL,true);
        if(phone)return new Match(Slot.PHONE,true);
        if(!predicted.isEmpty()&&!denied(predicted)){Slot s=words(predicted);if(s!=null)return new Match(s,true);}
        Slot s=words(said);
        if(s!=null||denied(said))return new Match(s,false);
        if(cls==InputType.TYPE_CLASS_TEXT&&v==InputType.TYPE_TEXT_VARIATION_PERSON_NAME)return new Match(Slot.NAME,true);
        if(cls==InputType.TYPE_CLASS_TEXT&&v==InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS)return new Match(Slot.STREET,false);
        return NONE;
    }

    /** Lower case, umlauts spelled out, camel case and every non-letter as a break: "Haus-Nr." → ["haus","nr"]. */
    static List<String> tokens(String text){
        String t=text.replaceAll("([\\p{Ll}0-9])(\\p{Lu})","$1 $2").toLowerCase(Locale.ROOT)
            .replace("ä","ae").replace("ö","oe").replace("ü","ue").replace("ß","ss");
        List<String> out=new ArrayList<>();for(String p:t.split("[^a-z0-9]+"))if(!p.isEmpty())out.add(p);return out;
    }
    private static boolean has(List<String> said,String[] compact,String[] whole){
        for(String w:said){
            List<String> tokens=tokens(w);String joined=String.join("",tokens);
            for(String c:compact)if(joined.contains(c))return true;
            for(String t:whole)if(tokens.contains(t))return true;
        }
        return false;
    }
    private static boolean secret(List<String> said){
        return has(said,new String[]{"passw","kennw","passcode","creditcard","kreditkarte","cardnumber","kartennummer","securitycode","sicherheitscode",
            "onetime","einmalcode","einmalpasswort","verificationcode","bestaetigungscode","pruefnummer","cardholder","karteninhaber","nameoncard","creditcard"},
            new String[]{"pwd","pin","tan","otp","cvc","cvv","cc","iban","bic","card","cards","karte","karten"});
    }
    /** Fields that look like one of ours but are something else: search, coupon, message, user name, a phone prefix. */
    private static boolean denied(List<String> said){
        return has(said,new String[]{"search","suche","query","coupon","gutschein","voucher","promo","message","nachricht","comment","kommentar","betreff",
            "subject","captcha","birth","geburt","countrycode","vorwahl","nickname","displayname","username","benutzer","login","anmelde","account","konto",
            "filename","dateiname","steuer","spitzname","honorific","nameprefix","namesuffix","citycode","areacode","website","homepage","webadresse","webaddress","ipaddress","maiden","mutter","haustier",
            "sicherheitsfrage","securityquestion","stadtteil","ortsteil","district","bezirk","nummerzusatz","hausnrzusatz"},
            new String[]{"q","dob","tax","vat","date","datum","user","url","web"});
    }
    /** Words that may stand around a bare "name" without naming something else: "Ihr Name", "Full name (optional)". */
    private static final Set<String> FILLER=new HashSet<>(Arrays.asList("your","ihr","ihre","dein","deine","full","voller","vollstaendiger","complete",
        "the","der","die","das","des","person","personal","contact","kontakt","optional","required","pflichtfeld","billing","shipping","input","field",
        "feld","txt","text","id","form","enter","bitte","please","edit"));
    private static Slot words(List<String> said){
        if(said.isEmpty())return null;
        if(denied(said))return null;
        // A field that asks for the further given names gets them; an initial, or "middle" with anything else, stays empty.
        if(has(said,new String[]{"middlename","namemiddle","additionalname","mittelname","zweitname","zweitervorname","weiterevornamen","weiterervorname"},new String[0]))
            return has(said,new String[]{"initial"},new String[0])?null:Slot.MIDDLE;
        if(has(said,new String[]{"middle"},new String[0]))return null;
        if(has(said,new String[]{"email","emailaddress"},new String[]{"mail"}))return Slot.EMAIL;
        if(has(said,new String[]{"phone","telefon","mobilnummer","mobilfunk","handy","mobilenumber"},new String[]{"tel","mobil","mobile","fon"}))return Slot.PHONE;
        // Combined labels ("PLZ / Ort", "Straße und Hausnummer", "Vor- und Nachname") get both values in one field.
        boolean postal=has(said,new String[]{"postalcode","postcode","zipcode","postleitzahl"},new String[]{"zip","plz"});
        boolean city=has(said,new String[]{"city","town","stadt","wohnort","locality","ortschaft","addresslevel2"},new String[]{"ort"});
        if(postal)return city?Slot.POSTAL_CITY:Slot.POSTAL;
        if(has(said,new String[]{"addressline2","address2","addressline3","adresszusatz","adresszeile2","zeile2","line2","apartment","suite","addressextra"},
            new String[]{"zusatz","apt","appartement"}))return Slot.EXTRA;
        boolean house=has(said,new String[]{"hausnummer","hausnr","housenumber","housenr","streetnumber","buildingnumber"},new String[]{"hnr"})||exactly(said,"nr");
        boolean street=has(said,new String[]{"street","strasse","addressline1"},new String[]{"str"});
        if(house)return street?Slot.STREET:Slot.HOUSE;
        if(has(said,new String[]{"country"},new String[]{"land"}))return Slot.COUNTRY;
        if(has(said,new String[]{"state","region","province","bundesland","county","kanton","addresslevel1"},new String[0]))return null;
        if(city)return Slot.CITY;
        if(has(said,new String[]{"company","firma","firmen","organisation","organization","unternehmen"},new String[0]))return Slot.COMPANY;
        boolean first=has(said,new String[]{"firstname","givenname","vorname","forename","namefirst"},new String[]{"fname"});
        boolean last=has(said,new String[]{"lastname","familyname","surname","nachname","familienname","namelast"},new String[]{"lname"});
        if(last&&(first||has(said,new String[0],new String[]{"vor","first"})))return Slot.NAME;
        if(first&&has(said,new String[0],new String[]{"und","and"})&&has(said,new String[0],new String[]{"name"}))return Slot.NAME;
        // "Name, Vorname" asks for "Mustermann, Erika"; "Vorname Name" for the name as it is said.
        for(String w:said){List<String> t=tokens(w);int name=t.indexOf("name"),vorname=t.indexOf("vorname");
            if(name>=0&&vorname>=0)return name<vorname?Slot.FAMILY_GIVEN:Slot.NAME;}
        if(first)return Slot.GIVEN;
        if(last)return Slot.FAMILY;
        if(has(said,new String[]{"fullname"},new String[0]))return Slot.NAME;
        if(street||has(said,new String[]{"address","adresse","anschrift"},new String[0]))return Slot.STREET;
        // A bare name only: "Name der Schule", "Event name" or "Mother's maiden name" name something else.
        for(String w:said){List<String> t=new ArrayList<>(tokens(w));t.removeAll(FILLER);if(t.equals(Collections.singletonList("name")))return Slot.NAME;}
        return null;
    }
    private static boolean exactly(List<String> said,String token){for(String w:said)if(tokens(w).equals(Collections.singletonList(token)))return true;return false;}

    /**
     * The value for each field of one form, or null where it stays empty. A street field takes the house number too when the form
     * has no field of its own for it; a name field given and family name (the further given names only where a field asks for
     * them). Secrets and unknown fields stay empty.
     */
    static String[] fill(Slot[] slots,String[] profile){return fill(slots,new String[slots.length],profile);}
    /** The address section of a field from its autocomplete ("section-a shipping", "billing"), "" when it names none. */
    static String section(String autocomplete){
        if(autocomplete==null)return "";
        StringBuilder b=new StringBuilder();
        for(String part:autocomplete.trim().toLowerCase(Locale.ROOT).split("\\s+"))if(part.startsWith("section-")||part.equals("shipping")||part.equals("billing"))b.append(part).append(' ');
        return b.toString().trim();
    }
    /** As fill, with each field's section: a house number field keeps the number out of the street of its own section only
     *  (a field without a section belongs to every section). */
    static String[] fill(Slot[] slots,String[] sections,String[] profile){
        String[] out=new String[slots.length];
        for(int i=0;i<slots.length;i++){
            Slot s=slots[i];if(s==null||s==Slot.SECRET)continue;
            boolean house=false;
            if(s==Slot.STREET)for(int j=0;j<slots.length;j++)if(slots[j]==Slot.HOUSE&&same(sections[i],sections[j]))house=true;
            String value;
            switch(s){
            case NAME:value=join(" ",at(profile,Profile.Field.GIVEN),at(profile,Profile.Field.FAMILY));break;
            case GIVEN:value=at(profile,Profile.Field.GIVEN);break;
            case MIDDLE:value=at(profile,Profile.Field.MIDDLE);break;
            case FAMILY:value=at(profile,Profile.Field.FAMILY);break;
            case COMPANY:value=at(profile,Profile.Field.COMPANY);break;
            case STREET:value=house?at(profile,Profile.Field.STREET):join(" ",at(profile,Profile.Field.STREET),at(profile,Profile.Field.HOUSE));break;
            case HOUSE:value=at(profile,Profile.Field.HOUSE);break;
            case EXTRA:value=at(profile,Profile.Field.EXTRA);break;
            case POSTAL:value=at(profile,Profile.Field.POSTAL);break;
            case CITY:value=at(profile,Profile.Field.CITY);break;
            case FAMILY_GIVEN:value=join(", ",at(profile,Profile.Field.FAMILY),at(profile,Profile.Field.GIVEN));break;
            case POSTAL_CITY:value=join(" ",at(profile,Profile.Field.POSTAL),at(profile,Profile.Field.CITY));break;
            case COUNTRY:value=at(profile,Profile.Field.COUNTRY);break;
            case EMAIL:value=at(profile,Profile.Field.EMAIL);break;
            default:value=at(profile,Profile.Field.PHONE);break;
            }
            out[i]=value.isEmpty()?null:value;
        }
        return out;
    }
    /** One tap of an offer: the value of every field (null where it stays empty), and the kind of field it shows in (null: every field). */
    static final class Offer {
        final String[] values;final Slot only;
        Offer(String[] values,Slot only){this.values=values;this.only=only;}
    }
    /**
     * What Satz offers for one form, each entry one tap: the first fills every field that may be filled with the default
     * values and shows in each of them. Then one more for each further e-mail address and phone number: the same form with
     * that one in every field of its kind, shown only in the fields of that kind. Android asks once per form and keeps the
     * answer for the fields focused later (emulator check of c87b1e0), so the further ones cannot wait for the focus.
     * offered says which fields may be filled at all; empty when the field in focus gets nothing.
     */
    static List<Offer> datasets(Slot[] slots,String[] sections,boolean[] offered,int focus,Profile.Details details){
        List<Offer> out=new ArrayList<>();
        String[] first=fill(slots,sections,details.values);
        for(int i=0;i<first.length;i++)if(!offered[i])first[i]=null;
        if(focus<0||focus>=first.length||first[focus]==null)return out;
        out.add(new Offer(first,null));
        for(Slot kind:new Slot[]{Slot.EMAIL,Slot.PHONE}){
            boolean asked=false;for(int i=0;i<first.length;i++)if(slots[i]==kind&&first[i]!=null)asked=true;
            List<String> all=kind==Slot.EMAIL?details.emails:details.phones;
            for(int k=1;asked&&k<all.size();k++){
                String[] next=first.clone();
                for(int i=0;i<next.length;i++)if(slots[i]==kind&&next[i]!=null)next[i]=all.get(k);
                out.add(new Offer(next,kind));
            }
        }
        return out;
    }
    private static boolean same(String a,String b){return a==null||b==null||a.isEmpty()||b.isEmpty()||a.equals(b);}
    private static String at(String[] profile,Profile.Field f){String v=f.ordinal()<profile.length?profile[f.ordinal()]:null;return v==null?"":v;}
    private static String join(String sep,String a,String b){return a.isEmpty()?b:b.isEmpty()?a:a+sep+b;}
}

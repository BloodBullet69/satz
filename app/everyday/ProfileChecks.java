package ink.satz;

import android.text.InputType;
import android.util.AtomicFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.*;

/** Desktop checks of the autofill profile (memory_bench.py profile): which field of a form gets which value, from Android
 *  hints, HTML attributes and German and English labels; secrets never; storage encrypted, cleared, unreadable files kept. */
final class ProfileChecks {
    static final javax.crypto.SecretKey KEY=new SecretKeySpec(new byte[16],"AES");
    static final class Store extends Profile {
        Store(File f){super(new AtomicFile(f));}
        @Override javax.crypto.SecretKey key(){return KEY;}
    }
    /** A store whose key can fail, as a keystore that is briefly unavailable. */
    static final class Flaky extends Profile {
        volatile boolean broken;
        Flaky(File f){super(new AtomicFile(f));}
        @Override javax.crypto.SecretKey key()throws Exception{if(broken)throw new java.security.KeyStoreException("unavailable");return KEY;}
    }
    static final Map<String,Boolean> checks=new LinkedHashMap<>();
    static final JSONArray fields=new JSONArray();
    static int right,wrong,secretsKept,secretsTotal;
    static android.view.inputmethod.EditorInfo editor(int type,String hint){
        android.view.inputmethod.EditorInfo e=new android.view.inputmethod.EditorInfo();e.inputType=type;e.hintText=hint;return e;
    }
    static void check(String name,boolean ok){checks.put(name,ok);if(!ok)System.err.println("FAILED "+name);}
    static final int TEXT=InputType.TYPE_CLASS_TEXT,EMAIL=TEXT|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,PASSWORD=TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD,
        WEB_PASSWORD=TEXT|InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,PHONE=InputType.TYPE_CLASS_PHONE,NAME=TEXT|InputType.TYPE_TEXT_VARIATION_PERSON_NAME,
        PIN=InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD,NUMBER=InputType.TYPE_CLASS_NUMBER;

    /** One field: expected slot (null for none), then how it describes itself. */
    static void field(String form,ProfileFields.Slot want,String[] hints,String htmlType,String autocomplete,int inputType,String... words){
        ProfileFields.Slot got=ProfileFields.classify(hints,htmlType,autocomplete,inputType,words);
        boolean ok=got==want;if(ok)right++;else wrong++;
        if(want==ProfileFields.Slot.SECRET){secretsTotal++;if(got==ProfileFields.Slot.SECRET)secretsKept++;}
        JSONObject o=new JSONObject();
        try{o.put("form",form);o.put("said",String.join(" | ",words));o.put("hints",hints==null?"":String.join(",",hints));o.put("html",(htmlType==null?"":htmlType)+" "+(autocomplete==null?"":autocomplete));
            o.put("want",String.valueOf(want));o.put("got",String.valueOf(got));o.put("ok",ok);}catch(JSONException e){throw new IllegalStateException(e);}
        fields.put(o);
        if(!ok)System.err.println("FIELD "+o);
    }
    static String[] h(String... s){return s;}

    public static void main(String[] args)throws Exception{
        ProfileFields.Slot GIVEN=ProfileFields.Slot.GIVEN,FAMILY=ProfileFields.Slot.FAMILY,FULL=ProfileFields.Slot.NAME,COMPANY=ProfileFields.Slot.COMPANY,
            STREET=ProfileFields.Slot.STREET,HOUSE=ProfileFields.Slot.HOUSE,EXTRA=ProfileFields.Slot.EXTRA,POSTAL=ProfileFields.Slot.POSTAL,CITY=ProfileFields.Slot.CITY,
            COUNTRY=ProfileFields.Slot.COUNTRY,MAIL=ProfileFields.Slot.EMAIL,TEL=ProfileFields.Slot.PHONE,SECRET=ProfileFields.Slot.SECRET;

        // Android app with autofill hints (androidx HintConstants and View.AUTOFILL_HINT_*).
        String f="app-hints";
        field(f,FULL,h("name"),null,null,NAME,"Name");
        field(f,STREET,h("postalAddressStreetAddress"),null,null,TEXT,"Street");
        field(f,POSTAL,h("postalCode"),null,null,TEXT,"Postal code");
        field(f,CITY,h("postalAddressLocality"),null,null,TEXT,"City");
        field(f,MAIL,h("emailAddress"),null,null,EMAIL,"E-mail");
        field(f,TEL,h("phoneNumber"),null,null,PHONE,"Phone");
        field(f,SECRET,h("password"),null,null,PASSWORD,"Password");
        field(f,SECRET,h("smsOTPCode"),null,null,NUMBER,"Code");
        field(f,SECRET,h("creditCardNumber"),null,null,NUMBER,"Card");
        field(f,GIVEN,h("personGivenName"),null,null,NAME);
        field(f,FAMILY,h("personFamilyName"),null,null,NAME);
        field(f,null,h("postalAddressRegion"),null,null,TEXT,"Address region");
        field(f,null,h("username"),null,null,TEXT,"Username");
        field(f,MAIL,h("username"),null,null,EMAIL,"E-mail");

        // German web shop checkout with autocomplete.
        f="web-autocomplete-de";
        field(f,GIVEN,null,"text","shipping given-name",TEXT,"vorname","Vorname");
        field(f,FAMILY,null,"text","shipping family-name",TEXT,"nachname","Nachname");
        field(f,COMPANY,null,"text","organization",TEXT,"firma","Firma (optional)");
        field(f,STREET,null,"text","shipping address-line1",TEXT,"strasse","Straße und Hausnummer");
        field(f,EXTRA,null,"text","shipping address-line2",TEXT,"zusatz","Adresszusatz");
        field(f,POSTAL,null,"text","shipping postal-code",TEXT,"plz","PLZ");
        field(f,CITY,null,"text","shipping address-level2",TEXT,"ort","Ort");
        field(f,COUNTRY,null,"text","shipping country-name",TEXT,"land","Land");
        field(f,MAIL,null,"email","email",TEXT,"email","E-Mail-Adresse");
        field(f,TEL,null,"tel","tel",TEXT,"telefon","Telefon");
        field(f,SECRET,null,"password","new-password",TEXT,"passwort","Passwort");
        field(f,SECRET,null,"text","cc-number",TEXT,"kartennummer","Kartennummer");
        field(f,SECRET,null,"text","one-time-code",TEXT,"code","Bestätigungscode");

        // German form without autocomplete, only names, ids and labels.
        f="web-labels-de";
        field(f,GIVEN,null,"text",null,TEXT,"firstname","Vorname");
        field(f,FAMILY,null,"text",null,TEXT,"lastname","Nachname");
        field(f,STREET,null,"text",null,TEXT,"street","Straße");
        field(f,HOUSE,null,"text",null,TEXT,"housenumber","Hausnr.");
        field(f,HOUSE,null,"text",null,TEXT,"hnr","Nr.");
        field(f,POSTAL,null,"text",null,TEXT,"zip","Postleitzahl");
        field(f,CITY,null,"text",null,TEXT,"city","Wohnort");
        field(f,MAIL,null,"text",null,TEXT,"mail","E-Mail");
        field(f,TEL,null,"text",null,TEXT,"mobil","Handynummer");
        field(f,null,null,"text",null,TEXT,"geburtsdatum","Geburtsdatum");
        field(f,null,null,"text",null,TEXT,"gutschein","Gutscheincode");
        field(f,null,null,"text",null,TEXT,"bundesland","Bundesland");
        field(f,null,null,"text",null,TEXT,"nachricht","Ihre Nachricht");
        field(f,SECRET,null,"text",null,TEXT,"iban","IBAN");
        field(f,null,null,"search",null,TEXT,"q","Suche");
        field(f,FULL,null,"text",null,TEXT,"name","Ihr Name");
        field(f,null,null,"text",null,TEXT,"benutzername","Benutzername");
        field(f,null,null,"text",null,TEXT,"vorwahl","Ländervorwahl");
        field(f,STREET,null,"text",null,TEXT,"id_street","Anschrift");

        // English form with labels.
        f="web-labels-en";
        field(f,FULL,null,"text",null,TEXT,"fullName","Full name");
        field(f,STREET,null,"text",null,TEXT,"address1","Address line 1");
        field(f,EXTRA,null,"text",null,TEXT,"address2","Apartment, suite, etc.");
        field(f,CITY,null,"text",null,TEXT,"town","Town/City");
        field(f,null,null,"text",null,TEXT,"county","County");
        field(f,POSTAL,null,"text",null,TEXT,"postcode","Postcode");
        field(f,COUNTRY,null,"text",null,TEXT,"country","Country");
        field(f,TEL,null,"text",null,TEXT,"phone","Phone number");
        field(f,MAIL,null,"text",null,TEXT,"emailAddress","Email address");
        field(f,null,null,"text",null,TEXT,"website","Website");
        field(f,null,null,"text",null,TEXT,"promo","Promo code");
        field(f,SECRET,null,"text",null,TEXT,"cvv","Security code");
        field(f,SECRET,null,"text",null,TEXT,"pin","PIN");

        // Android app fields with only a hint text or view id; input types alone.
        f="app-words";
        field(f,STREET,null,null,null,TEXT,"Straße","street_input");
        field(f,POSTAL,null,null,null,NUMBER,"PLZ","plz_input");
        field(f,CITY,null,null,null,TEXT,"Ort","city_input");
        field(f,FULL,null,null,null,NAME);
        field(f,MAIL,null,null,null,EMAIL,"Benutzer");
        field(f,TEL,null,null,null,PHONE);
        field(f,SECRET,null,null,null,PIN,"PIN");
        field(f,SECRET,null,null,null,WEB_PASSWORD,"Kennwort");
        field(f,SECRET,null,null,null,TEXT,"Passwort eingeben");
        field(f,null,null,null,null,TEXT,"Nachricht schreiben");
        field(f,null,null,null,null,TEXT);

        // Chrome's own field predictions, as web fields may carry them.
        f="chrome-predictions";
        field(f,GIVEN,null,"text",null,TEXT,"NAME_FIRST");
        field(f,FAMILY,null,"text",null,TEXT,"NAME_LAST");
        field(f,FULL,null,"text",null,TEXT,"NAME_FULL");
        // Since docs/research/meine-angaben-mehrere.md a field that asks for the further given names gets them (before: left empty).
        field(f,ProfileFields.Slot.MIDDLE,null,"text",null,TEXT,"NAME_MIDDLE");
        field(f,null,null,"text",null,TEXT,"NAME_MIDDLE_INITIAL");
        field(f,null,null,"text",null,TEXT,"NAME_HONORIFIC_PREFIX");
        field(f,STREET,null,"text",null,TEXT,"ADDRESS_HOME_LINE1");
        field(f,EXTRA,null,"text",null,TEXT,"ADDRESS_HOME_LINE2");
        field(f,STREET,null,"text",null,TEXT,"ADDRESS_HOME_STREET_NAME");
        field(f,HOUSE,null,"text",null,TEXT,"ADDRESS_HOME_HOUSE_NUMBER");
        field(f,POSTAL,null,"text",null,TEXT,"ADDRESS_HOME_ZIP");
        field(f,CITY,null,"text",null,TEXT,"ADDRESS_HOME_CITY");
        field(f,null,null,"text",null,TEXT,"ADDRESS_HOME_STATE");
        field(f,COUNTRY,null,"text",null,TEXT,"ADDRESS_HOME_COUNTRY");
        field(f,TEL,null,"text",null,TEXT,"PHONE_HOME_WHOLE_NUMBER");
        field(f,null,null,"text",null,TEXT,"PHONE_HOME_CITY_CODE");
        field(f,null,null,"text",null,TEXT,"PHONE_HOME_COUNTRY_CODE");
        field(f,MAIL,null,"text",null,TEXT,"EMAIL_ADDRESS");
        field(f,COMPANY,null,"text",null,TEXT,"COMPANY_NAME");
        field(f,null,null,"text",null,TEXT,"USERNAME");
        field(f,SECRET,null,"text",null,TEXT,"ACCOUNT_CREATION_PASSWORD");
        field(f,SECRET,null,"text",null,TEXT,"CREDIT_CARD_NUMBER");

        // Second development set (after the review of 5f5b73e): combined labels, names of something else, cards, districts.
        // Written for the rules, not taken from the independent review's probe, which stays the test.
        f="dev2-combined-and-names";
        ProfileFields.Slot BOTH=ProfileFields.Slot.POSTAL_CITY;
        field(f,STREET,null,"text",null,TEXT,"Straße, Nr.");
        field(f,STREET,null,"text",null,TEXT,"Strasse + Hausnummer");
        field(f,STREET,null,"text",null,TEXT,"street_and_number");
        field(f,STREET,null,"text",null,TEXT,"Straßenname");
        field(f,null,null,"text",null,TEXT,"Hausnummer-Zusatz");
        field(f,FULL,null,"text",null,TEXT,"Vorname und Name");
        field(f,FULL,null,"text",null,TEXT,"First and last name");
        field(f,BOTH,null,"text",null,TEXT,"PLZ und Ort");
        field(f,BOTH,null,"text",null,TEXT,"Zip/City");
        field(f,null,null,"text",null,TEXT,"Ortsteil");
        field(f,COUNTRY,null,"text",null,TEXT,"Country/Region");
        field(f,TEL,null,"text",null,TEXT,"Mobilfunk");
        field(f,COMPANY,null,"text",null,TEXT,"Organisation name");
        field(f,COMPANY,null,"text",null,TEXT,"Name of company");
        field(f,null,null,"text",null,TEXT,"Hotelname");
        field(f,null,null,"text",null,TEXT,"Name des Ansprechpartners");
        field(f,null,null,"text",null,TEXT,"Recipient name");
        field(f,null,null,"text",null,TEXT,"Geburtsname");
        field(f,null,null,"text",null,TEXT,"Sicherheitsfrage");
        field(f,null,null,"text",null,TEXT,"Kontoinhaber");
        field(f,SECRET,null,"text",null,TEXT,"Card holder");
        field(f,SECRET,null,"text",null,TEXT,"Gift card number");
        field(f,SECRET,null,"text",null,TEXT,"Kundenkartennummer");
        field(f,EXTRA,null,"text",null,TEXT,"Adresszusatz (optional)");
        field(f,FULL,null,"text",null,TEXT,"Name (Pflichtfeld)");
        field(f,FULL,null,"text",null,TEXT,"billing_name");
        field(f,ProfileFields.Slot.FAMILY_GIVEN,null,"text",null,TEXT,"Name, Vorname");
        field(f,FULL,null,"text",null,TEXT,"Vorname Name");
        field(f,GIVEN,null,"text",null,TEXT,"First name");

        // Parts of a phone number and e-mail codes (review of dc1c038).
        f="dev3-phone-parts-codes";
        field(f,null,null,"tel","tel-extension",PHONE,"ext");
        field(f,null,null,"tel","tel-local-prefix",PHONE,"prefix");
        field(f,null,null,"tel","tel-local-suffix",PHONE,"suffix");
        field(f,TEL,null,"tel","tel",PHONE,"phone");
        field(f,SECRET,h("emailOTPCode"),null,null,TEXT,"Code");
        field(f,SECRET,h("smsOTPCode"),null,null,NUMBER);

        // Sure only from hints, autocomplete, the field's own type or the browser's prediction; words alone are not.
        check("sure_from_autocomplete",ProfileFields.match(null,"text","postal-code",null,TEXT,"plz").sure);
        check("sure_from_hint",ProfileFields.match(h("postalAddressLocality"),null,null,null,TEXT).sure);
        check("sure_from_type",ProfileFields.match(null,null,null,null,EMAIL).sure);
        check("sure_from_prediction",ProfileFields.match(null,"text",null,"ADDRESS_HOME_CITY",TEXT,"field7").sure&&
            ProfileFields.match(null,"text",null,"ADDRESS_HOME_CITY",TEXT,"field7").slot==CITY);
        check("words_not_sure",!ProfileFields.match(null,"text",null,null,TEXT,"Wohnort").sure);
        check("prediction_secret",ProfileFields.match(null,"text",null,"CREDIT_CARD_NAME_FULL",TEXT,"Name").slot==SECRET);
        String[] pc=new String[Profile.Field.values().length];Arrays.fill(pc,"");pc[Profile.Field.POSTAL.ordinal()]="12345";pc[Profile.Field.CITY.ordinal()]="Musterstadt";
        String[] fg=new String[Profile.Field.values().length];Arrays.fill(fg,"");fg[Profile.Field.GIVEN.ordinal()]="Erika";fg[Profile.Field.FAMILY.ordinal()]="Mustermann";
        check("fill_family_given","Mustermann, Erika".equals(ProfileFields.fill(new ProfileFields.Slot[]{ProfileFields.Slot.FAMILY_GIVEN},fg)[0]));
        check("fill_postal_city","12345 Musterstadt".equals(ProfileFields.fill(new ProfileFields.Slot[]{BOTH},pc)[0]));

        // Autofill chips in the bar (SatzIME.chipsAllowed): never in a password field, also when Android continues a form there.
        int T=InputType.TYPE_CLASS_TEXT,N=InputType.TYPE_CLASS_NUMBER;
        check("chips_not_in_password",!SatzIME.chipsAllowed(editor(T|InputType.TYPE_TEXT_VARIATION_PASSWORD,null))&&
            !SatzIME.chipsAllowed(editor(T|InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,null))&&
            !SatzIME.chipsAllowed(editor(T|InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,null))&&
            !SatzIME.chipsAllowed(editor(N|InputType.TYPE_NUMBER_VARIATION_PASSWORD,null)));
        check("chips_not_in_password_by_hint",!SatzIME.chipsAllowed(editor(T,"Passwort"))&&!SatzIME.chipsAllowed(editor(T,"Kennwort eingeben"))&&
            !SatzIME.chipsAllowed(editor(T,"Password"))&&!SatzIME.chipsAllowed(editor(N,"PIN")));
        check("chips_in_form_fields",SatzIME.chipsAllowed(editor(T|InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,"E-Mail"))&&
            SatzIME.chipsAllowed(editor(T|InputType.TYPE_TEXT_VARIATION_PERSON_NAME,"Name"))&&SatzIME.chipsAllowed(editor(T,"Benutzername"))&&
            SatzIME.chipsAllowed(editor(T|InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS,null))&&SatzIME.chipsAllowed(editor(N,"Postleitzahl")));
        check("chips_not_without_field",!SatzIME.chipsAllowed(null));
        check("fields_all_right",wrong==0);
        check("secrets_never_filled",secretsKept==secretsTotal);

        // What each field of a form gets.
        String[] p=new String[Profile.Field.values().length];Arrays.fill(p,"");
        p[Profile.Field.GIVEN.ordinal()]="Erika";p[Profile.Field.FAMILY.ordinal()]="Mustermann";p[Profile.Field.STREET.ordinal()]="Musterstraße";
        p[Profile.Field.HOUSE.ordinal()]="12a";p[Profile.Field.POSTAL.ordinal()]="12345";p[Profile.Field.CITY.ordinal()]="Musterstadt";
        p[Profile.Field.EMAIL.ordinal()]="erika@example.org";
        String[] one=ProfileFields.fill(new ProfileFields.Slot[]{FULL,STREET,POSTAL,CITY,MAIL,SECRET,TEL,null},p);
        check("fill_street_with_number_without_house_field","Musterstraße 12a".equals(one[1]));
        check("fill_full_name","Erika Mustermann".equals(one[0]));
        check("fill_secret_empty",one[5]==null);
        check("fill_missing_phone_empty",one[6]==null);
        check("fill_unknown_empty",one[7]==null);
        String[] two=ProfileFields.fill(new ProfileFields.Slot[]{GIVEN,FAMILY,STREET,HOUSE,COMPANY},p);
        // Withholding an unsure house number field must not change the street value: the form decides, the offer follows.
        String[] withHouse=ProfileFields.fill(new ProfileFields.Slot[]{STREET,HOUSE},p);
        check("fill_street_alone_with_house_field","Musterstraße".equals(withHouse[0]));
        // Sections: a billing house number field leaves the shipping street with its number (review of 0ddb175).
        String[] split=ProfileFields.fill(new ProfileFields.Slot[]{STREET,STREET,HOUSE},
            new String[]{ProfileFields.section("shipping street-address"),ProfileFields.section("billing address-line1"),ProfileFields.section("billing")},p);
        check("fill_sections_apart","Musterstraße 12a".equals(split[0])&&"Musterstraße".equals(split[1])&&"12a".equals(split[2]));
        check("fill_no_section_shared","Musterstraße".equals(ProfileFields.fill(new ProfileFields.Slot[]{STREET,HOUSE},new String[]{"shipping",""},p)[0]));
        check("fill_split_street_house","Musterstraße".equals(two[2])&&"12a".equals(two[3]));
        check("fill_split_names","Erika".equals(two[0])&&"Mustermann".equals(two[1]));
        check("fill_empty_company",two[4]==null);
        p[Profile.Field.GIVEN.ordinal()]="";
        check("fill_name_without_given","Mustermann".equals(ProfileFields.fill(new ProfileFields.Slot[]{FULL},p)[0]));

        // Further given names: only a field that asks for them, never as part of a whole name; an initial stays empty.
        ProfileFields.Slot MID=ProfileFields.Slot.MIDDLE;
        check("middle_from_hints",ProfileFields.classify(h("personMiddleName"),null,null,NAME)==MID&&ProfileFields.classify(null,"text","additional-name",TEXT,"mname")==MID
            &&ProfileFields.match(null,"text","additional-name",null,TEXT).sure);
        check("middle_from_words",ProfileFields.classify(null,"text",null,TEXT,"middleName","Middle name")==MID&&ProfileFields.classify(null,"text",null,TEXT,"Zweitname")==MID
            &&ProfileFields.classify(null,"text",null,TEXT,"Weitere Vornamen")==MID&&ProfileFields.classify(null,"text",null,TEXT,"Zweiter Vorname (optional)")==MID
            &&!ProfileFields.match(null,"text",null,null,TEXT,"Zweitname").sure);
        check("middle_initial_empty",ProfileFields.classify(h("personMiddleInitial"),null,null,TEXT)==null&&ProfileFields.classify(null,"text",null,TEXT,"Middle initial")==null
            &&ProfileFields.classify(null,"text",null,TEXT,"mi","M.I.")==null&&ProfileFields.classify(null,"text",null,TEXT,"Middle")==null);
        check("middle_leaves_others",ProfileFields.classify(null,"text",null,TEXT,"Vorname")==GIVEN&&ProfileFields.classify(null,"text",null,TEXT,"Nachname")==FAMILY
            &&ProfileFields.classify(null,"text",null,TEXT,"Name der Mittelschule")==null);
        p[Profile.Field.GIVEN.ordinal()]="Erika";p[Profile.Field.MIDDLE.ordinal()]="Maria";
        String[] mid=ProfileFields.fill(new ProfileFields.Slot[]{GIVEN,MID,FAMILY,FULL,ProfileFields.Slot.FAMILY_GIVEN},p);
        check("fill_middle_only_where_asked","Erika".equals(mid[0])&&"Maria".equals(mid[1])&&"Erika Mustermann".equals(mid[3])&&"Mustermann, Erika".equals(mid[4]));
        p[Profile.Field.MIDDLE.ordinal()]="";
        check("fill_middle_empty",ProfileFields.fill(new ProfileFields.Slot[]{MID},p)[0]==null);

        // Several e-mail addresses and phone numbers: one tap per address, only in a field of that kind.
        p[Profile.Field.PHONE.ordinal()]="0151 5550100";
        Profile.Details several=new Profile.Details(p,Arrays.asList("erika@example.org","e.mustermann@example.com","em@example.net"),Arrays.asList("0151 5550100","030 5550199"));
        ProfileFields.Slot[] form={GIVEN,FAMILY,MAIL,TEL,SECRET,MAIL};String[] none=new String[form.length];boolean[] every={true,true,true,true,true,true};
        // Android asks once per form, whatever field has the focus then: every further address and number is in the answer,
        // each shown only in the fields of its kind (emulator check of c87b1e0: focus on the name first lost the second address).
        List<ProfileFields.Offer> inName=ProfileFields.datasets(form,none,every,0,several),inMail=ProfileFields.datasets(form,none,every,2,several);
        check("first_set_shows_everywhere",inName.get(0).only==null&&"erika@example.org".equals(inName.get(0).values[2])&&"0151 5550100".equals(inName.get(0).values[3]));
        check("further_sets_whatever_the_focus",inName.size()==4&&inMail.size()==4&&inName.get(1).only==MAIL&&inName.get(2).only==MAIL&&inName.get(3).only==TEL
            &&"e.mustermann@example.com".equals(inName.get(1).values[2])&&"em@example.net".equals(inName.get(2).values[2])&&"030 5550199".equals(inName.get(3).values[3]));
        boolean sameWhateverFocus=true;for(int k=0;k<4;k++)sameWhateverFocus&=Arrays.equals(inName.get(k).values,inMail.get(k).values)&&inName.get(k).only==inMail.get(k).only;
        check("sets_same_for_every_focus",sameWhateverFocus);
        check("further_email_fills_whole_form","Erika".equals(inMail.get(1).values[0])&&"Mustermann".equals(inMail.get(1).values[1])&&"0151 5550100".equals(inMail.get(1).values[3])
            &&"e.mustermann@example.com".equals(inMail.get(1).values[5])&&inMail.get(1).values[4]==null);
        check("further_phone_keeps_default_email","erika@example.org".equals(inName.get(3).values[2])&&"Erika".equals(inName.get(3).values[0]));
        check("nothing_in_secret_or_empty_focus",ProfileFields.datasets(form,none,every,4,several).isEmpty()
            &&ProfileFields.datasets(new ProfileFields.Slot[]{COMPANY,MAIL},new String[2],new boolean[]{true,true},0,several).isEmpty());
        // A form without a phone field gets no data set for a further number; one whose e-mail field may not be filled none for a further address.
        check("no_further_set_without_its_field",ProfileFields.datasets(new ProfileFields.Slot[]{GIVEN,MAIL},new String[2],new boolean[]{true,true},0,several).size()==3
            &&ProfileFields.datasets(new ProfileFields.Slot[]{GIVEN,MAIL},new String[2],new boolean[]{true,false},0,several).size()==1);
        // A field that may not be filled (read from words alone, not in focus) stays empty in every set.
        List<ProfileFields.Offer> held=ProfileFields.datasets(form,none,new boolean[]{true,true,true,true,true,false},2,several);
        check("unsure_field_empty_in_every_set",held.size()==4&&held.get(0).values[5]==null&&held.get(2).values[5]==null);
        Profile.Details single=new Profile.Details(p,Collections.singletonList("erika@example.org"),Collections.singletonList("0151 5550100"));
        check("single_values_as_before",ProfileFields.datasets(form,none,every,2,single).size()==1&&ProfileFields.datasets(form,none,every,2,single).get(0).only==null
            &&Arrays.equals(ProfileFields.datasets(form,none,every,2,single).get(0).values,ProfileFields.fill(form,none,p)));

        // Storage.
        File dir=new File(args[0]);dir.mkdirs();File file=new File(dir,"profile.v1");
        Store s=new Store(file);s.drain();
        check("new_profile_empty",s.isEmpty()&&!file.exists());
        s.set(Profile.Field.STREET,"  Musterstraße\t  ");s.set(Profile.Field.CITY,"Musterstadt");s.set(Profile.Field.EMAIL,"x".repeat(200));s.drain();
        check("clean_whitespace","Musterstraße".equals(s.values()[Profile.Field.STREET.ordinal()]));
        check("cut_to_max",s.values()[Profile.Field.EMAIL.ordinal()].length()==Profile.MAX_LENGTH);
        // #77: the strip leaves out a remembered entry that Satz's own chip shows already; only the stored values count.
        check("shows_own_value",s.shows("musterstadt")&&s.shows(" Musterstraße ")&&!s.shows("Musterstr")&&!s.shows("")&&!s.shows(null));
        byte[] blob=Files.readAllBytes(file.toPath());
        check("file_encrypted",!new String(blob,StandardCharsets.ISO_8859_1).contains("Musterstadt")&&!new String(blob,StandardCharsets.UTF_8).contains("Musterstadt"));
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,KEY,new GCMParameterSpec(128,Arrays.copyOf(blob,12)));
        check("file_opens_with_key",new String(c.doFinal(blob,12,blob.length-12),StandardCharsets.UTF_8).contains("Musterstadt"));
        Store again=new Store(file);again.drain();
        check("roundtrip",Arrays.equals(s.values(),again.values()));
        again.set(Profile.Field.CITY,"");again.drain();
        check("field_cleared","".equals(again.values()[Profile.Field.CITY.ordinal()]));
        again.clear();again.drain();
        check("clear_deletes_file",!file.exists()&&again.isEmpty());
        s.set(Profile.Field.CITY,"Musterstadt");s.drain();
        Store last=new Store(file);last.set(Profile.Field.CITY,"");last.set(Profile.Field.STREET,"");last.set(Profile.Field.EMAIL,"");last.drain();
        check("all_empty_deletes_file",!file.exists());
        // A file that cannot be read stays as it is: a change waits, nothing is overwritten or lost.
        Files.write(file.toPath(),new byte[]{1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20,21,22,23,24,25,26,27,28,29,30});
        byte[] broken=Files.readAllBytes(file.toPath());
        Store bad=new Store(file);bad.drain();
        check("unreadable_reports_failed",bad.failed()&&bad.values()==null);
        bad.set(Profile.Field.CITY,"Anderswo");bad.drain();
        check("unreadable_not_overwritten",Arrays.equals(broken,Files.readAllBytes(file.toPath())));
        bad.clear();bad.drain();
        check("unreadable_cleared_on_request",!file.exists()&&bad.values()!=null);

        // A failed write says so and is retried by saving the same value again.
        File flakyFile=new File(dir,"flaky.v1");Flaky flaky=new Flaky(flakyFile);flaky.drain();
        flaky.broken=true;flaky.set(Profile.Field.CITY,"Musterstadt");flaky.drain();
        check("write_failure_reported",flaky.unsaved()&&!flakyFile.exists());
        flaky.broken=false;flaky.set(Profile.Field.CITY,"Musterstadt");flaky.drain();
        Store reread=new Store(flakyFile);reread.drain();
        check("write_retried_same_value",!flaky.unsaved()&&"Musterstadt".equals(reread.values()[Profile.Field.CITY.ordinal()]));

        // Several values: the first is the default, cleaned, no repeats, at most MAX_VALUES; kept through the file.
        File manyFile=new File(dir,"many.v1");Store many=new Store(manyFile);many.drain();
        many.set(Profile.Field.EMAIL,"erika@example.org");many.add(Profile.Field.EMAIL," e.mustermann@example.com ");many.add(Profile.Field.EMAIL,"ERIKA@example.org");
        many.add(Profile.Field.PHONE,"0151 5550100");many.set(Profile.Field.MIDDLE,"Maria");many.drain();
        check("add_appends_without_repeat",many.all(Profile.Field.EMAIL).equals(Arrays.asList("erika@example.org","e.mustermann@example.com")));
        check("first_added_is_default","0151 5550100".equals(many.values()[Profile.Field.PHONE.ordinal()])&&many.all(Profile.Field.PHONE).size()==1);
        check("count_all_values",many.count()==4);
        check("shows_further_value",many.shows("E.Mustermann@example.com")&&!many.shows("e.mustermann@example"));
        Store manyAgain=new Store(manyFile);manyAgain.drain();
        check("several_roundtrip",manyAgain.all(Profile.Field.EMAIL).equals(many.all(Profile.Field.EMAIL))&&"Maria".equals(manyAgain.values()[Profile.Field.MIDDLE.ordinal()])
            &&manyAgain.details().emails.size()==2&&manyAgain.details().phones.size()==1);
        byte[] manyBlob=Files.readAllBytes(manyFile.toPath());
        check("several_encrypted",!new String(manyBlob,StandardCharsets.ISO_8859_1).contains("mustermann"));
        manyAgain.setAll(Profile.Field.EMAIL,Arrays.asList("e.mustermann@example.com","erika@example.org"));manyAgain.drain();
        check("set_all_reorders_default","e.mustermann@example.com".equals(manyAgain.values()[Profile.Field.EMAIL.ordinal()])&&manyAgain.all(Profile.Field.EMAIL).size()==2);
        manyAgain.set(Profile.Field.EMAIL,"");manyAgain.drain();
        check("emptied_default_next_takes_over",manyAgain.all(Profile.Field.EMAIL).equals(Collections.singletonList("erika@example.org")));
        manyAgain.set(Profile.Field.EMAIL,"neu@example.org");manyAgain.drain();
        check("set_replaces_default_in_place",manyAgain.all(Profile.Field.EMAIL).equals(Collections.singletonList("neu@example.org")));
        List<String> eight=new ArrayList<>();for(int i=0;i<8;i++)eight.add("a"+i+"@example.org");
        manyAgain.setAll(Profile.Field.EMAIL,eight);manyAgain.add(Profile.Field.EMAIL,"zu.viel@example.org");manyAgain.drain();
        check("at_most_max_values",manyAgain.all(Profile.Field.EMAIL).size()==Profile.MAX_VALUES&&!manyAgain.shows("zu.viel@example.org"));
        manyAgain.setAll(Profile.Field.EMAIL,Collections.emptyList());manyAgain.setAll(Profile.Field.PHONE,Collections.emptyList());manyAgain.set(Profile.Field.MIDDLE,"");manyAgain.drain();
        check("several_all_empty_deletes_file",!manyFile.exists()&&manyAgain.isEmpty());
        manyAgain.setAll(Profile.Field.EMAIL,Arrays.asList("a@example.org","b@example.org"));manyAgain.drain();manyAgain.clear();manyAgain.drain();
        check("clear_forgets_further_values",manyAgain.all(Profile.Field.EMAIL).isEmpty()&&manyAgain.count()==0&&!manyAgain.shows("b@example.org"));

        // A file as 0.9.2 wrote it (version 1, eleven fields, one value each) reads unchanged; nothing is lost by the update.
        File oldFile=new File(dir,"old.v1");
        ByteArrayOutputStream oldBytes=new ByteArrayOutputStream();DataOutputStream old=new DataOutputStream(oldBytes);
        String[] oldValues={"Erika","Mustermann","","Musterstraße","12a","","12345","Musterstadt","Deutschland","erika@example.org","0151 5550100"};
        old.writeInt(0x53505231);old.writeInt(1);old.writeByte(oldValues.length);for(String v:oldValues)old.writeUTF(v);old.flush();
        Cipher oc=Cipher.getInstance("AES/GCM/NoPadding");oc.init(Cipher.ENCRYPT_MODE,KEY);byte[] oldEnc=oc.doFinal(oldBytes.toByteArray());
        try(FileOutputStream o=new FileOutputStream(oldFile)){o.write(oc.getIV());o.write(oldEnc);}
        Store upgraded=new Store(oldFile);upgraded.drain();
        boolean sameValues=upgraded.values()!=null;if(sameValues)for(int i=0;i<oldValues.length;i++)sameValues&=oldValues[i].equals(upgraded.values()[i]);
        check("version1_file_reads_unchanged",sameValues&&"".equals(upgraded.values()[Profile.Field.MIDDLE.ordinal()])
            &&upgraded.all(Profile.Field.EMAIL).equals(Collections.singletonList("erika@example.org"))&&upgraded.count()==9);
        upgraded.add(Profile.Field.EMAIL,"e.mustermann@example.com");upgraded.drain();
        Store upgradedAgain=new Store(oldFile);upgradedAgain.drain();
        boolean kept=upgradedAgain.values()!=null;if(kept)for(int i=0;i<oldValues.length;i++)kept&=oldValues[i].equals(upgradedAgain.values()[i]);
        check("version1_file_kept_after_first_change",kept&&upgradedAgain.all(Profile.Field.EMAIL).size()==2);

        JSONObject out=new JSONObject();
        out.put("fields_right",right);out.put("fields_wrong",wrong);out.put("secrets_total",secretsTotal);out.put("secrets_never_filled",secretsKept);
        JSONObject c2=new JSONObject();for(Map.Entry<String,Boolean> e:checks.entrySet())c2.put(e.getKey(),e.getValue());
        int passed=0;for(boolean b:checks.values())if(b)passed++;
        out.put("checks",c2);out.put("passed",passed);out.put("total",checks.size());out.put("fields",fields);
        System.out.println(out.toString(1));
        if(passed!=checks.size())System.exit(1);
    }
}

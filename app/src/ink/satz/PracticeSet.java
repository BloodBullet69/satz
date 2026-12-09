package ink.satz;

import java.util.*;

/**
 * Original short messages. Each day ten sentence frames, one variant per frame. With a focus, most of the ten are drawn
 * among the sentences that contain the writer's own weak spots (focus()); the rest stay random, so every key keeps coming up.
 */
final class PracticeSet {
    /** Sentences of the daily goal, and how many of them aim at the focus when there is one. */
    static final int DAILY=10,FOCUSED=7;
    /** A slip counts as a weak spot from this many days with it, before today. */
    static final int MISTAKE_DAYS=2;
    /** Keys need this many recorded taps to be compared (as Style.MIN_SAMPLES_PER_KEY), and this many such keys must exist. */
    static final int KEY_TAPS=30,KEYS_COMPARED=8;
    /** A key is a weak spot when its taps scatter this much more than on the median key. */
    static final double KEY_SPREAD=1.25;
    /** At most this many weak spots a day: two slips, two keys, three in all. */
    static final int MAX_MISTAKES=2,MAX_KEYS=2,MAX_TARGETS=3;
    /**
     * German frames first, from ENGLISH_FROM on English ones (the only ones for the typing language "English only", Lang).
     * Everyday messages with umlauts, ß, capitalised nouns, commas, questions and exclamations; English ones with "I". Every
     * word is in lex.pack, so the keyboard does not fight the sentence. Some frames carry the letters the others rarely use
     * (j, q, x, y, z, ä, ö, ü, ß), so a focus on them finds sentences.
     */
    private static final String[][] FRAMES={
        {"Ich bringe %s zum Treffen mit.","meinen Kalender","den Entwurf","die Kopfhörer","meine Notizen","das Ladekabel","die Unterlagen","das Werkzeug","eine Wasserflasche","die Schlüssel","ein Notizbuch"},
        {"Wir treffen uns %s.","am Bahnhof","an der Brücke","im Garten","vor dem Eingang","hinter der Bibliothek","in der Werkstatt","auf dem Marktplatz","neben dem Aufzug","am Fahrradständer","im Lesesaal"},
        {"Kannst du %s noch einmal prüfen?","die Uhrzeit","den Dateinamen","die Adresse","die Rechnung","den letzten Absatz","die Reihenfolge","den Anschluss","meine Änderung","die Rückmeldung","unsere Buchung"},
        {"Ich habe %s schon erledigt.","die Buchung","den Einkauf","die Anmeldung","den Abwasch","meine Hausaufgaben","die Vorbereitung","die Rückgabe","den Anruf","die Überweisung","den Papierkram"},
        {"Für morgen fehlt uns %s.","ein genauer Plan","eine Rückmeldung","die Bestätigung","der Haustürschlüssel","die Wegbeschreibung","ein zweites Kabel","die Teilnehmerliste","die Unterschrift","eine Fahrkarte","der Termin"},
        {"Bitte lege %s auf den Tisch.","den Brief","das Paket","die Zeitung","den Schlüssel","die Mappe","deine Zeichnung","die Brille","den Umschlag","das Foto","die Einladung"},
        {"Wir besprechen %s nach der Pause.","den Vorschlag","die Änderungen","den nächsten Schritt","die Rückfahrt","unsere Planung","die Lieferung","den Auftrag","den Zeitplan","deine Frage","das Ergebnis"},
        {"Ich freue mich auf %s.","unser Gespräch","den Ausflug","das Wochenende","deine Antwort","den Spaziergang","die Zusammenarbeit","das Abendessen","die nächsten Ferien","die Ausstellung","den Besuch"},
        {"Können wir %s verschieben?","das Meeting","den Check-in","den Workshop","den Call","die Design Review","das Team Lunch","den Launch","das Interview","den Testlauf","die Besprechung"},
        {"Das Update für %s ist fertig.","den Kalender","die App","das Dashboard","den Server","das Projekt","den Client","den Tracker","die Website","den Editor","den Chat"},
        {"Schick mir bitte %s per Mail.","den Screenshot","das Feedback","den Link","die Notizen","dein Update","den Report","das Ticket","die Checkliste","den Zeitplan","den Entwurf"},
        {"Beim letzten Test fehlte %s.","die Antwort","ein Hinweis","das Ergebnis","eine Datei","die Freigabe","der Kontext","eine Erklärung","der Kommentar","die Verbindung","eine Bestätigung"},
        {"Wir klären %s beim nächsten Check-in.","das Feedback","deinen Vorschlag","die Deadline","den Bug","den offenen Punkt","die Freigabe","den Termin","die Details","den nächsten Schritt","die Änderung"},
        {"Hast du %s schon gesehen?","meine Jacke","den großen Saal","das neue Quiz","die Quittung vom Taxi","den Bäcker","die Zeitschrift","das Projekt","die Fußgängerzone","den Fußweg","das Jahresprogramm"},
        {"Ich hole %s heute Nachmittag ab.","die Jogginghose","die Brötchen","das Zeugnis","die Gläser","den Koffer","das Geschenk","die Quittung","die Süßigkeiten","den Schlüsselbund","den Joghurt"},
        {"Wir sehen uns %s wieder.","draußen am Zaun","im Juli","beim Fußball","an der Straße","zum Frühstück","in zwei Wochen","nächstes Jahr","im Januar","bei der Ausstellung","am großen Platz"},
        {"Für den Ausflug brauchen wir %s.","mehr Zeit","eine warme Jacke","größere Taschen","frisches Obst","süße Brötchen","zwei Stühle","etwas Käse","ein Taxi","einen Jutebeutel","wasserfeste Schuhe"},
        {"Kommst du heute Abend %s?","mit zum Konzert","zum Essen vorbei","noch ins Büro","mit ins Kino","zum Training","auf einen Kaffee vorbei","noch zum Geburtstag","mit zur Probe","zu uns rüber","mit dem Fahrrad"},
        {"Danke für %s, das war wirklich lieb von dir.","die Blumen","das schöne Geschenk","deine Hilfe beim Umzug","den leckeren Kuchen","die Einladung","deine Nachricht","die Postkarte","die Fahrt zum Flughafen","den Tipp mit dem Café","deine Geduld"},
        {"Ich bin gleich da, ich muss nur noch %s.","kurz tanken","die Wäsche aufhängen","den Hund füttern","das Fahrrad abschließen","Brot kaufen","meine Tasche packen","einen Parkplatz suchen","schnell duschen","die Pflanzen gießen","die Kinder abholen"},
        {"Weißt du schon, %s?","wann der Zug fährt","wer morgen kocht","ob es regnen soll","wo wir uns treffen","wie lange der Laden offen hat","was wir mitbringen sollen","ob Jakob auch kommt","welcher Film läuft","wann die Party anfängt","ob noch Plätze frei sind"},
        {"Am Wochenende möchte ich %s.","endlich ausschlafen","den Keller aufräumen","meine Großeltern besuchen","ein Buch zu Ende lesen","im See schwimmen","eine Radtour machen","Pfannkuchen backen","das Regal aufbauen","mit Freunden grillen","früh joggen gehen"},
        {"Sorry, ich habe %s vergessen.","deinen Geburtstag","den Termin beim Zahnarzt","die Milch","meinen Regenschirm","deine Nummer","den Einkaufszettel","meine Brotdose","das Passwort","dein Ladekabel","unsere Verabredung"},
        {"Mein Zug kommt %s an.","etwas später","pünktlich um acht","erst nach Mitternacht","gleich am Hauptbahnhof","heute früher","auf Gleis drei","mit zehn Minuten Verspätung","morgen Vormittag","kurz nach neun","am Südbahnhof"},
        {"Gute Besserung, %s!","ruh dich gut aus","melde dich, wenn du etwas brauchst","trink viel Tee","bleib heute im Bett","ich denke an dich","wir vermissen dich","du schaffst das","ich bringe dir Suppe vorbei","schlaf dich richtig aus","nimm dir Zeit"},
        {"Wie war %s?","dein Vorstellungsgespräch","der Urlaub in Österreich","die Prüfung","euer Umzug","das Spiel gestern","die Hochzeit","dein erster Tag","die Führung im Museum","das Konzert","die Fahrt nach Hause"},
        {"Ich koche heute %s, möchtest du mitessen?","Gemüsesuppe","Nudeln mit Käse","Kartoffelsalat","Nudeln mit Tomatensoße","ein Curry","Pfannkuchen","Linsensuppe","Gulasch","Rührei mit Brot","Gemüse aus dem Ofen"},
        {"Vergiss nicht, %s mitzubringen.","den Schlüssel","deinen Ausweis","etwas zu trinken","die Fahrräder","die Gläser","warme Socken","Sonnencreme","das Kabel","dein Ladegerät","die Quittung"},
        {"Herzlichen Glückwunsch %s!","zum Geburtstag","zur bestandenen Prüfung","zum neuen Job","zur Hochzeit","zum Führerschein","zur neuen Wohnung","zum Nachwuchs","zum Jubiläum","zum Abschluss","zum ersten Platz"},
        {"Ich schaffe es heute leider nicht, %s.","es ist zu viel los","mir geht es nicht gut","der Bus fällt aus","ich muss länger arbeiten","mein Auto ist kaputt","das Wetter ist zu schlecht","ich bin völlig müde","meine Schwester braucht Hilfe","der Termin dauert länger","ich melde mich später"},
        {"Wo hast du %s gekauft?","die schöne Lampe","deine Schuhe","den Pullover","das Brot","die Kaffeemaschine","den Teppich","diese Äpfel","das Spielzeug","die Gewürze","deinen Rucksack"},
        {"Es ist zu %s, lass uns lieber drinnen bleiben.","kalt","heiß","windig","nass","spät","dunkel","glatt","neblig","stürmisch","laut"},
        {"Schöne Grüße %s!","aus dem Urlaub","von meiner Mutter","an deine Familie","aus München","vom Strand","an alle","aus der Küche","von Oma und Opa","aus dem Süden","an deinen Bruder"},
        {"Ich warte %s auf dich.","vor dem Kino","an der Haltestelle","im Café gegenüber","am Ausgang","unten im Flur","beim Bäcker","an der Kasse","im Auto","auf dem Parkplatz","neben der Apotheke"},
        {"Hast du Lust, %s?","am Samstag wandern zu gehen","heute Abend Karten zu spielen","mit mir einzukaufen","morgen früh zu joggen","zusammen Pizza zu backen","ins Schwimmbad zu gehen","einen Film zu schauen","am Sonntag zu frühstücken","Tischtennis zu spielen","die Ausstellung anzuschauen"},
        {"Bitte denk daran, %s.","die Heizung auszumachen","das Fenster zu schließen","den Ofen auszuschalten","die Katze zu füttern","die Tür abzuschließen","den Wecker zu stellen","die Rechnung zu bezahlen","Oma anzurufen","den Termin abzusagen","die Wäsche abzunehmen"},
        {"Morgen soll es %s werden.","sonnig","regnerisch","richtig heiß","ziemlich kühl","stürmisch","wärmer","frostig","schwül","bewölkt","freundlich"},
        {"Ich bin gerade %s, ich rufe dich später zurück.","im Zug","beim Arzt","in einer Besprechung","im Supermarkt","beim Sport","unterwegs","mit dem Hund draußen","auf der Autobahn","bei meinen Eltern","in der Bücherei"},
        {"Für die Party fehlen noch %s.","Getränke","ein paar Stühle","Servietten","Luftballons","Eiswürfel","die Lautsprecher","Teller und Becher","Chips","Kerzen","Lichterketten"},
        {"Das Paket ist %s angekommen.","heute Morgen","beim Nachbarn","leider beschädigt","schon gestern","pünktlich","ohne Lieferschein","in der Packstation","völlig durchnässt","endlich","am Freitag"},
        {"Could you bring %s tomorrow?","the charger","your headphones","a spare cable","the notebook","my umbrella","the schedule","the tickets","your camera","the samples","my jacket"},
        {"We can meet %s after lunch.","at the station","beside the fountain","near the entrance","outside the library","in the courtyard","by the river","at the corner","in the workshop","near the market","under the bridge"},
        {"Please check %s before we leave.","the address","the weather","the booking","your calendar","the directions","the receipt","the map","the connection","the timetable","the forecast"},
        {"I have already sent %s.","the message","the invitation","our itinerary","the invoice","the attachment","the confirmation","my notes","the estimate","your ticket","the photographs"},
        {"We should discuss %s this week.","our schedule","the changes","your proposal","the delivery","the return trip","the next step","the results","the new layout","the budget","the details"},
        {"Please leave %s on my desk.","the envelope","the spare key","the folder","the receipt","your sketch","the documents","the package","the letter","my glasses","the instructions"},
        {"I am looking forward to %s.","our trip","the weekend","your visit","the exhibition","the concert","our conversation","the next chapter","the new release","the workshop","your reply"},
        {"Remember to save %s before the update.","the draft","the document","your changes","the settings","the project","the notes","the screenshots","the recording","your bookmarks","the spreadsheet"},
        {"Please send %s when you have a minute.","the meeting link","your feedback","the summary","the final report","a reminder","your availability","the checklist","the reference","the confirmation","the new file"},
        {"I need %s before the meeting starts.","another minute","a quiet room","your signature","the agenda","the latest figures","the password reset link","some coffee","the invitation","a charging cable","the slides"},
        {"The team found %s during the review.","a small mistake","a missing section","another solution","an easier route","a better example","the right setting","a broken link","the original draft","an empty field","a useful shortcut"},
        {"Did you enjoy %s yesterday?","the jazz concert","the quiz night","the boxing match","your journey","the pizza","the zoo","the yoga class","the quiet evening","the jungle tour","the exhibition"},
        {"Just let me know %s.","which day works","if you need a box","how the quiz went","when you are ready","your exact address","the next topic","if the size fits","when the taxi arrives","what you think","before Friday"},
        {"I will be there %s.","in ten minutes","around six","right after work","as soon as I can","before the show starts","with the kids","by bike","in a quarter of an hour","early tomorrow","after my run"},
        {"Thanks so much for %s!","the lovely flowers","your help yesterday","the birthday card","dinner last night","the lift home","checking in on me","the quick reply","lending me your car","the great advice","such a fun evening"},
        {"Do you want to grab %s later?","a coffee","some lunch","a quick bite","a drink","a pizza","an ice cream","breakfast","a sandwich","dessert","a smoothie"},
        {"Sorry, I forgot %s.","to call you back","your question","the milk","my keys at home","to reply","about the meeting","to water the plants","the password","to lock the door","to bring the cake"},
        {"How was %s?","your job interview","the trip to Scotland","the exam","your first day","the wedding","the game last night","the movie","your weekend","the dentist","the flight"},
        {"I think %s.","we should leave soon","it might rain later","the shop closes at nine","you are right","the train is delayed","I lost my gloves","the party starts at eight","the pizza is ready","the soup needs salt","I left my phone in the car"},
        {"Happy birthday, %s!","have an amazing day","enjoy every minute","I hope you get spoiled","see you at dinner","the cake is on me","we all miss you","you deserve a break","hope it is a great one","lots of love","have fun tonight"},
        {"Can you pick up %s on your way home?","some bread","the dry cleaning","a few lemons","the kids","my parcel","a dozen eggs","the prescription","some batteries","a bag of rice","cat food"},
        {"Where did you buy %s?","those shoes","that lamp","your jacket","the bread","this coffee","your backpack","the plants","that quilt","these apples","the picture frame"},
        {"I am stuck %s, start without me.","in traffic","at work","on the train","in a meeting","at the doctor","behind a tractor","at the airport","in a long queue","on a call","at the bank"},
        {"We are out of %s again.","milk","coffee","toilet paper","dish soap","oranges","olive oil","sugar","yogurt","frozen peas","jam"},
        {"Feel better soon, %s!","get plenty of rest","I will bring you soup","we are thinking of you","drink lots of tea","take all the time you need","call me if you need anything","stay warm","the team says hi","the kids made you a card","sleep well"},
        {"Have you seen %s anywhere?","my blue scarf","the car keys","the remote","my glasses","the scissors","the dog lead","my wallet","the phone charger","the spare blanket","the puzzle box"}
    };
    /** One weak spot: a slip with its signature (Kind.MISTAKE) or a key (Kind.KEY), and the text a sentence needs to practise it. */
    static final class Target {
        enum Kind { MISTAKE, KEY }
        final Kind kind;final String pattern,text;
        Target(Kind kind,String pattern,String text){this.kind=kind;this.pattern=pattern;this.text=text;}
    }
    /** Index of the first English frame in FRAMES. */
    private static final int ENGLISH_FROM=40;
    private static final String[][] ENGLISH=Arrays.copyOfRange(FRAMES,ENGLISH_FROM,FRAMES.length);
    private static String[][] frames(boolean english){return english?ENGLISH:FRAMES;}
    /** What one day's practice aims at, strongest first, and in which sentences: English only or both languages. Empty: random sentences as before. */
    static final class Focus {
        static final Focus NONE=new Focus(Collections.emptyList(),false),NONE_ENGLISH=new Focus(Collections.emptyList(),true);
        final List<Target> targets;final boolean english;
        Focus(List<Target> targets){this(targets,false);}
        Focus(List<Target> targets,boolean english){this.targets=Collections.unmodifiableList(new ArrayList<>(targets));this.english=english;}
        boolean isEmpty(){return targets.isEmpty();}
        static Focus none(boolean english){return english?NONE_ENGLISH:NONE;}
    }
    /**
     * The text a sentence needs to practise a slip signature: the letter or the pair that was meant (r for e>r, ei for
     * ie>ei, x for a missing x) or the letter typed once too often. Empty for anything else.
     */
    static String practiseText(String signature){
        int arrow=signature.indexOf('>');if(arrow<0)return "";
        String typed=signature.substring(0,arrow),meant=signature.substring(arrow+1),text=meant.isEmpty()?typed:meant;
        for(int i=0;i<text.length();i++)if(!Character.isLetter(text.charAt(i)))return "";
        return text;
    }
    /**
     * Weak spots from data Satz already keeps. mistakeDays: slip signature → days it was fixed before today (Vault
     * "practice"). keys: letter → {taps, mean x, mean y, variance x, variance y} of one keyboard profile, in key widths and
     * heights (Insights.KeyStats). A slip counts from MISTAKE_DAYS days on, more days first. A key counts when its taps
     * lie further from its centre (offset and scatter together) than KEY_SPREAD times the median key's, worst first.
     * Weak spots no sentence frame can practise are left out.
     */
    static Focus focus(Map<String,Integer> mistakeDays,Map<String,double[]> keys){return focus(mistakeDays,keys,false);}
    /** As above, among the English sentences only when english. */
    static Focus focus(Map<String,Integer> mistakeDays,Map<String,double[]> keys,boolean english){
        String[][] set=frames(english);
        List<Target> targets=new ArrayList<>();Set<String> texts=new HashSet<>();
        List<Map.Entry<String,Integer>> slips=new ArrayList<>(mistakeDays.entrySet());
        slips.sort((a,b)->a.getValue().equals(b.getValue())?a.getKey().compareTo(b.getKey()):b.getValue()-a.getValue());
        int mistakes=0;
        for(Map.Entry<String,Integer> slip:slips){
            String text=practiseText(slip.getKey());
            if(mistakes>=MAX_MISTAKES||slip.getValue()<MISTAKE_DAYS||text.isEmpty()||frames(set,text)<2||!texts.add(text))continue;
            targets.add(new Target(Target.Kind.MISTAKE,slip.getKey(),text));mistakes++;
        }
        Map<String,Double> spread=new TreeMap<>();
        for(Map.Entry<String,double[]> key:keys.entrySet()){
            double[] k=key.getValue();
            if(key.getKey().length()!=1||!Character.isLetter(key.getKey().charAt(0))||k.length<5||k[0]<KEY_TAPS)continue;
            spread.put(key.getKey(),Math.sqrt(k[1]*k[1]+k[3]+k[2]*k[2]+k[4]));
        }
        if(spread.size()>=KEYS_COMPARED){
            List<Double> sorted=new ArrayList<>(spread.values());Collections.sort(sorted);
            int mid=sorted.size()/2;double median=sorted.size()%2==1?sorted.get(mid):(sorted.get(mid-1)+sorted.get(mid))/2;
            List<Map.Entry<String,Double>> worst=new ArrayList<>(spread.entrySet());
            worst.sort((a,b)->Double.compare(b.getValue(),a.getValue()));
            int weakKeys=0;
            for(Map.Entry<String,Double> key:worst){
                if(weakKeys>=MAX_KEYS||targets.size()>=MAX_TARGETS||key.getValue()<KEY_SPREAD*median)break;
                String letter=key.getKey().toLowerCase(Locale.ROOT);
                if(frames(set,letter)<2||!texts.add(letter))continue;
                targets.add(new Target(Target.Kind.KEY,letter,letter));weakKeys++;
            }
        }
        while(targets.size()>MAX_TARGETS)targets.remove(targets.size()-1);
        return targets.isEmpty()?Focus.none(english):new Focus(targets,english);
    }
    private static String sentence(String[][] set,int frame,int variant){return set[frame][0].replace("%s",set[frame][variant]);}
    private static int occurrences(String sentence,String text){
        String lower=sentence.toLowerCase(Locale.ROOT);int n=0;
        for(int at=lower.indexOf(text);at>=0;at=lower.indexOf(text,at+1))n++;
        return n;
    }
    /** Sentence frames with at least one variant that contains text. */
    private static int frames(String[][] set,String text){
        int n=0;
        for(int f=0;f<set.length;f++)for(int v=1;v<set[f].length;v++)if(occurrences(sentence(set,f,v),text)>0){n++;break;}
        return n;
    }
    /** Which weak spot each sentence of today(day,focus) practises, by sentence; sentences drawn at random are missing. */
    static Map<String,Target> aims(long day,Focus focus){return draw(day,focus).aims;}
    private static final class Day {final List<String> sentences=new ArrayList<>();final Map<String,Target> aims=new HashMap<>();}
    static List<String> today(long day){return today(day,Focus.NONE);}
    /**
     * The day's ten sentences, each from another frame. With a focus, FOCUSED of them go to its weak spots in turn, each
     * drawn among the unused frames' sentences that contain the weak spot (weighted by how often), the rest at random.
     */
    static List<String> today(long day,Focus focus){return new ArrayList<>(draw(day,focus).sentences);}
    private static Day draw(long day,Focus focus){
        Random random=new Random(day*1000003L+413);
        String[][] set=frames(focus.english);
        Day today=new Day();boolean[] used=new boolean[set.length];
        for(int slot=0;slot<FOCUSED&&!focus.isEmpty();slot++){
            Target target=focus.targets.get(slot%focus.targets.size());
            List<int[]> hits=new ArrayList<>();
            for(int f=0;f<set.length;f++)if(!used[f])for(int v=1;v<set[f].length;v++){
                int n=occurrences(sentence(set,f,v),target.text);
                for(int i=0;i<n;i++)hits.add(new int[]{f,v});
            }
            if(hits.isEmpty())continue;
            int[] hit=hits.get(random.nextInt(hits.size()));used[hit[0]]=true;
            String chosen=sentence(set,hit[0],hit[1]);today.sentences.add(chosen);today.aims.put(chosen,target);
        }
        List<String> rest=new ArrayList<>();
        for(int f=0;f<set.length;f++){String chosen=sentence(set,f,1+random.nextInt(set[f].length-1));if(!used[f])rest.add(chosen);}
        Collections.shuffle(rest,random);
        today.sentences.addAll(rest.subList(0,DAILY-today.sentences.size()));
        Collections.shuffle(today.sentences,random);return today;
    }
    static String prompt(long day,int index){return prompt(day,index,Focus.NONE);}
    /** Sentence index of the day: the ten of today(day,focus), then extra sentences at random. */
    static String prompt(long day,int index,Focus focus){
        List<String> daily=today(day,focus);
        if(index<daily.size())return daily.get(index);
        List<String> extra=new ArrayList<>();
        for(String[] frame:frames(focus.english))for(int i=1;i<frame.length;i++){
            String sentence=frame[0].replace("%s",frame[i]);
            if(!daily.contains(sentence))extra.add(sentence);
        }
        int offset=index-daily.size();
        Collections.shuffle(extra,new Random(day*1000003L+911+offset/extra.size()));
        return extra.get(offset%extra.size());
    }
    static String signature(String wrong,String right){
        String a=Predictor.norm(wrong),b=Predictor.norm(right);
        if(a.length()<3||b.length()<3||a.length()>26||b.length()>26||Math.abs(a.length()-b.length())>1)return "";
        int i=0;while(i<a.length()&&i<b.length()&&a.charAt(i)==b.charAt(i))i++;
        if(a.equals(b))return "";
        if(a.length()==b.length()){
            if(a.regionMatches(i+1,b,i+1,a.length()-i-1))return a.charAt(i)+">"+b.charAt(i);
            if(i+1<a.length()&&a.charAt(i)==b.charAt(i+1)&&a.charAt(i+1)==b.charAt(i)&&a.substring(i+2).equals(b.substring(i+2)))return a.substring(i,i+2)+">"+b.substring(i,i+2);
        }else if(a.length()>b.length()&&a.substring(i+1).equals(b.substring(i)))return a.charAt(i)+">";
        else if(b.length()>a.length()&&a.substring(i).equals(b.substring(i+1)))return ">"+b.charAt(i);
        return "";
    }
}


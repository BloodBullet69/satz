package ink.satz;

import java.util.*;

/** Original short messages. Rotate ten sentence frames each day, then draw one variant per frame. */
final class PracticeSet {
    private static final String[][] FRAMES={
        {"Ich bringe %s zum Treffen mit.","meinen Kalender","den Entwurf","die Kopfhörer","meine Notizen","das Ladekabel","die Unterlagen","das Werkzeug","eine Wasserflasche","die Schlüssel","ein Notizbuch"},
        {"Wir treffen uns %s.","am Bahnhof","an der Brücke","im Garten","vor dem Eingang","hinter der Bibliothek","in der Werkstatt","auf dem Marktplatz","neben dem Aufzug","am Fahrradständer","im Lesesaal"},
        {"Kannst du %s noch einmal prüfen?","die Uhrzeit","den Dateinamen","die Lieferadresse","die Rechnung","den letzten Absatz","die Reihenfolge","den Anschluss","meine Änderung","die Rückmeldung","unsere Buchung"},
        {"Ich habe %s schon erledigt.","die Buchung","den Einkauf","die Anmeldung","den Abwasch","meine Hausaufgaben","die Vorbereitung","die Rückgabe","den Anruf","die Überweisung","den Papierkram"},
        {"Für morgen fehlt uns %s.","ein genauer Plan","eine Rückmeldung","die Bestätigung","der Haustürschlüssel","die Wegbeschreibung","ein Ersatzkabel","die Teilnehmerliste","die Unterschrift","eine Fahrkarte","der Termin"},
        {"Bitte lege %s auf den Tisch.","den Brief","das Paket","die Zeitung","den Schlüssel","die Mappe","deine Zeichnung","die Brille","den Umschlag","das Foto","die Einladung"},
        {"Wir besprechen %s nach der Pause.","den Vorschlag","die Änderungen","den nächsten Schritt","die Rückfahrt","unsere Planung","die Lieferung","den Auftrag","den Zeitplan","deine Frage","das Ergebnis"},
        {"Ich freue mich auf %s.","unser Gespräch","den Ausflug","das Wochenende","deine Antwort","den Spaziergang","die Zusammenarbeit","das Abendessen","die nächsten Ferien","die Ausstellung","den Besuch"},
        {"Können wir %s verschieben?","das Meeting","den Check-in","den Workshop","den Call","die Design Review","das Team Lunch","den Launch","das Interview","den Testlauf","die Feedbackrunde"},
        {"Das Update für %s ist fertig.","den Kalender","die App","das Dashboard","den Server","das Projekt","den Client","den Tracker","die Website","den Editor","den Chat"},
        {"Schick mir bitte %s per Mail.","den Screenshot","das Feedback","den Downloadlink","die Notizen","dein Update","den Report","das Ticket","die Checkliste","den Zeitplan","den Entwurf"},
        {"Beim letzten Test fehlte %s.","die Antwort","ein Hinweis","das Ergebnis","eine Datei","die Freigabe","der Kontext","eine Erklärung","der Kommentar","die Verbindung","eine Bestätigung"},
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
        {"Wir klären %s beim nächsten Check-in.","das Feedback","deinen Vorschlag","die Deadline","den Bug","den offenen Punkt","die Freigabe","den Termin","die Details","den nächsten Schritt","die Änderung"}
    };
    static List<String> today(long day){
        Random random=new Random(day*1000003L+413);
        List<String> pool=new ArrayList<>();
        for(String[] frame:FRAMES)pool.add(frame[0].replace("%s",frame[1+random.nextInt(frame.length-1)]));
        Collections.shuffle(pool,random);return new ArrayList<>(pool.subList(0,10));
    }
    static String prompt(long day,int index){
        List<String> daily=today(day);
        if(index<daily.size())return daily.get(index);
        List<String> extra=new ArrayList<>();
        for(String[] frame:FRAMES)for(int i=1;i<frame.length;i++){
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


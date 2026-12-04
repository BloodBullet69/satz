package ink.satz;

import java.util.*;

/**
 * Desktop checks of the "Charakter" logic that decides what the keyboard plays and what the milestones say
 * (charakter_checks.py): the rhythm of typing (heat, streak without deleting, best tempo, doubled word, words that
 * trigger a reaction) and the six milestone strands. Pure logic, times are given, nothing is stored here.
 */
final class CharakterChecks {
    static final Map<String,Boolean> checks=new LinkedHashMap<>();
    static void check(String name,boolean ok){checks.put(name,ok);if(!ok)System.err.println("FAILED "+name);}

    public static void main(String[] args){
        rhythm();tempo();triggers();milestones();levels();
        int failed=0;for(boolean ok:checks.values())if(!ok)failed++;
        System.out.println("{\"checks\":"+checks.size()+",\"failed\":"+failed+"}");
        System.exit(failed==0?0:1);
    }

    static void rhythm(){
        Charakter.Rhythm r=new Charakter.Rhythm();
        check("heat is zero without keys",r.heat(0)==0);
        for(int i=0;i<4;i++)r.key(i*100);
        check("four keys in two seconds give no heat",r.heat(400)==0);
        for(int i=4;i<18;i++)r.key(i*100);
        check("eighteen keys in two seconds give full heat",r.heat(1800)==1f);
        check("heat cools within two seconds",r.heat(1800+2001)==0);
        Charakter.Rhythm s=new Charakter.Rhythm();
        Charakter.Word w=null;
        for(int i=0;i<12;i++)w=s.word("wort"+i,i*1000);
        check("twelve words make a streak of twelve",s.streak()==12&&w.streak==12);
        check("flow shows from ten words",w.flow);
        Charakter.Rhythm nine=new Charakter.Rhythm();Charakter.Word last=null;for(int i=0;i<9;i++)last=nine.word("w"+i,i);
        check("nine words are not flow",!last.flow);
        int ended=s.deleted();
        check("deleting ends the streak and reports its length",ended==12&&s.streak()==0);
        check("a second delete reports nothing",s.deleted()==0);
        Charakter.Rhythm d=new Charakter.Rhythm();
        d.word("die",0);
        check("same word twice is doubled",d.word("Die",100).doubled);
        check("a different word is not doubled",!d.word("Katze",200).doubled);
        d.sentenceEnd();
        check("a sentence end separates doubled words",!d.word("Katze",300).doubled);
    }
    static void tempo(){
        Charakter.Rhythm r=new Charakter.Rhythm();
        // 40 words per minute: one word every 1.5 s.
        int best=0;for(int i=0;i<20;i++)best=Math.max(best,r.word("w",i*1500).tempo);
        check("no tempo before thirty seconds",best==0);
        for(int i=20;i<=40;i++)best=Math.max(best,r.word("w",i*1500).tempo);
        check("forty words per minute over thirty seconds",best==40);
        Charakter.Rhythm p=new Charakter.Rhythm();int seen=0;long t=0;
        for(int i=0;i<15;i++){t+=1500;seen=Math.max(seen,p.word("w",t).tempo);}
        t+=9000;
        for(int i=0;i<15;i++){t+=1500;seen=Math.max(seen,p.word("w",t).tempo);}
        check("a pause longer than eight seconds starts over",seen==0);
        Charakter.Rhythm q=new Charakter.Rhythm();int fast=0;
        for(int i=0;i<=60;i++)fast=Math.max(fast,q.word("w",i*600L).tempo);
        check("one hundred words per minute",fast==100);
    }
    static void triggers(){
        Charakter.Rhythm r=new Charakter.Rhythm();
        check("Regen rains",r.word("Regen",0).trigger==Charakter.Trigger.RAIN);
        check("the same trigger rests a minute",r.word("Regen",30_000).trigger==null);
        check("and comes again after it",r.word("regen",61_000).trigger==Charakter.Trigger.RAIN);
        check("confetti in English",r.word("confetti",0).trigger==Charakter.Trigger.CONFETTI);
        check("haha laughs",r.word("haha",0).trigger==Charakter.Trigger.LAUGH);
        check("psst hushes",r.word("psst",0).trigger==Charakter.Trigger.HUSH);
        check("Nacht alone is nothing",r.word("Nacht",0).trigger==null);
        Charakter.Rhythm n=new Charakter.Rhythm();n.word("gute",0);
        check("gute Nacht says good night",n.word("Nacht",100).trigger==Charakter.Trigger.NIGHT);
        Charakter.Rhythm e=new Charakter.Rhythm();e.word("good",0);
        check("good night too",e.word("night",100).trigger==Charakter.Trigger.NIGHT);
        check("party popper emoji",Charakter.Trigger.emoji("🎉")==Charakter.Trigger.CONFETTI);
        check("red heart emoji",Charakter.Trigger.emoji("❤️")==Charakter.Trigger.HEART);
        check("crying laughing emoji",Charakter.Trigger.emoji("😂")==Charakter.Trigger.LAUGH);
        check("other emoji are nothing",Charakter.Trigger.emoji("😀")==null);
    }
    static void milestones(){
        Milestones.State none=Milestones.state(Milestones.Strand.WRITTEN,null);
        check("no value means no data",!none.known()&&none.reached==0);
        Milestones.State some=Milestones.state(Milestones.Strand.WRITTEN,12_480L);
        check("12,480 words reach two of four stages",some.reached==2&&!some.complete());
        check("progress to the third stage",Math.abs(some.progress(2)-(12_480-10_000)/40_000f)<1e-6);
        check("reached stages are full",some.progress(0)==1&&some.progress(1)==1);
        check("later stages are empty",some.progress(3)==0);
        check("next goal is the third stage",some.next()==Milestones.Strand.WRITTEN.stages[2]);
        Milestones.State done=Milestones.state(Milestones.Strand.FLOW,250L);
        check("the last stage completes the strand",done.complete()&&done.next()<0);
        int[] before={0,0,0,0,0,0},after={1,0,0,0,0,0};
        check("a newly reached stage is news",Milestones.newlyReached(before,after)==Milestones.Strand.WRITTEN);
        check("no change is no news",Milestones.newlyReached(after,after)==null);
        for(Milestones.Strand s:Milestones.Strand.values()){
            boolean rising=true;for(int i=1;i<s.stages.length;i++)rising&=s.stages[i]>s.stages[i-1];
            check(s+" stages rise",rising&&s.stages.length>=3);
        }
        check("accuracy needs enough touches",Milestones.accuracy(new float[63],0)==null);
        float[] bins=new float[Insights.KeyStats.COLS*Insights.KeyStats.ROWS];
        bins[3*Insights.KeyStats.COLS+4]=900;bins[0]=100;
        check("nine in ten on the key",Milestones.accuracy(bins,1000)==90L);
    }
    static void levels(){
        check("classic has no parts",Charakter.Part.of(Charakter.CLASSIC).isEmpty());
        check("lively has the lively parts only",Charakter.Part.of(Charakter.LIVELY).stream().allMatch(p->p.level==Charakter.LIVELY));
        check("playful includes lively",Charakter.Part.of(Charakter.PLAYFUL).containsAll(Charakter.Part.of(Charakter.LIVELY)));
        check("each strand unlocks one thing",Milestones.Strand.values().length==Charakter.Unlock.values().length);
    }
}

package ink.satz;

import java.util.List;
import static ink.satz.AppChecks.require;

/** Exercise actual stored ranks with an explicit logical day; never change the Android clock. */
final class HorizonChecks {
    static void run(Vault vault){
        String stable="Quarzfenster",recent="Quarzsonde",typo="Quarzflehner",cue="blauer versuch";
        String rival="Quarzfenstert",damaged="quarrzfensterx";
        String[] words={stable,recent,typo,rival};
        for(String word:words)vault.forget(word);
        try{
            for(int i=0;i<15;i++)vault.observe(cue,typo,1);
            require(!vault.personal(cue,"quar",1).contains(typo),"single-day repetition");
            vault.observe(cue,stable,1);vault.observe(cue,stable,2);
            require(vault.personal(cue,"qu",2).contains(stable),"two-day matching prefix");
            require(!vault.personal(cue,"",2).contains(stable)&&!vault.personal("","quar",2).contains(stable),"premature broad promotion");
            require(!vault.personal(cue,"qua",13).contains(stable),"expired provisional context");
            for(int day=3;day<=12;day++)vault.observe(cue,stable,day);
            require(vault.personal("","quar",95).contains(stable),"established word lost after months");
            require(stable.equals(vault.repair(damaged,true)),"two mistaps in established spelling");
            require(vault.repair(damaged,false)==null,"learned repair when learning disabled");
            vault.observe(cue,rival,90);vault.personal(cue,"quar",90);
            require(stable.equals(vault.repair(damaged,true)),"single-day competitor");
            vault.observe(cue,rival,91);vault.observe(cue,rival,92);vault.personal(cue,"quar",92);
            require(vault.repair(damaged,true)==null,"ambiguous two-edit personal repair");
            vault.forget(rival);vault.personal(cue,"quar",92);
            require(stable.equals(vault.repair(damaged,true)),"forgotten spelling still competes");
            for(int day=87;day<=94;day++)vault.observe(cue,recent,day);
            List<String> rank=vault.personal(cue,"quar",95);
            require(rank.get(0).equals(recent)&&rank.contains(stable),"changed preference did not outrank older evidence");
            vault.renameLearned(recent,"Quarzsensor");
            require(vault.personal(cue,"quar",95).get(0).equals("Quarzsensor"),"edited preference");
            vault.forgetContext(cue,"Quarzsensor");
            require(!vault.list("learn").toString().contains("\"ctx\":\"blauer versuch\",\"text\":\"Quarzsensor\""),"specific context removal");
            vault.forget("Quarzsensor");
            require(vault.personal(cue,"quar",95).get(0).equals(stable),"forgotten preference");
            require(!vault.personal(cue,"quar",95).contains(typo),"typo became durable");
        }finally{for(String word:words)vault.forget(word);vault.forget("Quarzsensor");}
    }
}


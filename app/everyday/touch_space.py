"""Paired replay of the Space decision with and without tap positions (Gboard plan step C).

The panel types real sentences as touch points like touch_bench.py (real TSI tap offsets on the Satz letter
geometry, conditions "normal" and "fuzzy"), with three differences that belong to this script's own splits:
  * tokens the treebank marks as misspelled (Typo=Yes) are context only, never typing targets, so a correct
    repair of a corpus typo is not counted as a false replacement;
  * 0.2 % of adjacent letter pairs are tapped in the wrong order (the touch panels of steps A and B had no
    swaps, which the released Space correction repairs; the rate is an assumption, not a measurement);
  * the panels are larger, because the target is about one false replacement per 1,000 correctly typed words.

Splits are frozen by file hash. Writers and texts are disjoint between them:
  dev:   UD German-GSD train, UD English-EWT train, TSI writers 01-08 (the gate is fitted and its threshold
         chosen here, cross-validated over blocks of sentences)
  test6: UD German-HDT train-b-2, UD English-GUM train and LinES dev, TSI writers 09-16 (held out; the writers
         were already used by test5 of steps A and B and test6d of step D, the sentences are new to every Satz panel).
         Measured once with the first thresholds (0.95 / 0.97 / 0.7).
  test7: UD German-HDT train-b-1, UD English-ESLSpok train, CTeTex test, LittlePrince test and ParTUT dev, TSI
         writers 09-16 again (held out; sentences new to every Satz panel and to the earlier touch review). Measured
         once with the stricter thresholds (0.95 / 0.98 / 0.8) chosen on dev after that review.
  test10s: UD German-LIT test, UD English-CHILDES dev and ESLSpok dev and test, TSI writers 09-16 again (held out for
         the recalibration of issues #59 and #61; sentences new to every Satz panel). Measured once with the variants
         chosen on dev before the run (--taps-baseline, one --gate per variant).
  test11s: XQuAD de contexts, Taskmaster-2 user turns (restaurant search, music), TSI writers 09-16 again (held out for
         the combined thresholds chosen after the review of the combined thresholds; no part-of-speech tags, so no name counts).
  test12s: the odd half of the Denglisch Reddit corpus and the user turns of the Schema-Guided Dialogue test part, TSI
         writers 09-16 again (held out for the neural context at Space, touch_space_neural.py; measured once with --neural).
  test15s: GermEval-2014 NER train and the user turns of Taskmaster-3 data_00 (each sentence once), TSI writers 09-16 again
         (held out for swaps in the tap decoder, TouchDecoder.swapped, issue #61; measured once with the tables refitted on dev).
  test16s: the user turns of Taskmaster-3 data_01 (each sentence once), English only, TSI writers 09-16 again (held out for the
         typing language "English only", --english; measured once against 0.8.8 with ENGLISH_MIN chosen on dev before the run).
  test14s: GermEval-2014 NER dev (Wikipedia and news) and the WNUT-17 dev and train parts (social media), TSI writers
         09-16 again (held out for the second question of the Space decision, touch_space_clean.py; measured once with the
         three pairs of costs fixed on dev before the run, one --clean per pair; entity tokens count as names).
  test20s: the test parts of WikiNEuRal de and en (Wikipedia sentences with entity tags), TSI writers 09-16 again (held out
         for the Shift gate, touch_space_shift.py; Shift words only: --split test20s reads the even sentences as natural
         Shift words, --split test20s-capitals the odd ones with planted mistakes; measured once per variant fixed on dev).
  test22c: the train parts of WikiNEuRal de and en, TSI writers 09-16 again (held out for the compounds read from lexicon
         parts, touch_space_compound.py heldout; Shift words only, even sentences natural, odd ones planted, the odd English
         ones typed on the German layout; measured once with the rule and the threshold fixed on dev before the download).

The baseline replays SpaceCorrection.correct() of a named commit on the resolved letters. The candidate replays
the working tree's correct(..., taps) with the tap positions SatzIME passes on. Both see the true previous words.
Only aggregate counts are written; no typed or target text is recorded.
Usage: python touch_space.py --split dev|test6|test7|test10s|crate|chat|swap --baseline <commit> [--taps-baseline]
       [--gate STRICT,THRESHOLD] results/touch-space/<name>.json
"capitals" (capitalized words at the start of a sentence and with Shift, with planted mistakes, see capitals()), "crate", "chat" and "swap" are dev-type checks on real misspellings, on correctly tapped rare short words and on
cleanly tapped words with two letters swapped, see misspelled(), chat() and swaps().
--taps-baseline replays the baseline commit with tap positions too (a gate against a gate instead of against the
letter rules of 0.6.6). --gate replaces the two thresholds of SpaceGate on the candidate side only, so threshold
variants are measured without editing the generated file. --clean does the same for the two costs of SpaceGateClean
(FALSE_COST,WRONG_COST; "off" switches the second question off).
"""
import argparse
import collections
import csv
import hashlib
import io
import json
import random
import re
import subprocess
import tempfile
import zipfile
from pathlib import Path

import fuzzy_replay as base
import touch_bench as bench

ROOT = base.ROOT
SOURCES = {
    "dev": {"de": [("de-train.conllu", None)], "en": [("en-train.conllu", None)]},
    # https://github.com/UniversalDependencies/UD_German-HDT (train-b-2), UD_English-GUM (train), UD_English-LinES (dev), tag r2.17.
    # No other Satz panel uses these files (HDT train-a-1, dev and test, GUM dev and test and LinES test are used up).
    "test6": {"de": [("ud6/de-hdt-train-b-2.conllu", "458e6698923cf952722fbffdcc74d3b7b12b45baacd3399a5f5276d63a943471")],
              "en": [("ud6/en-gum-train.conllu", "617aaf9a0e537c481cfc7604103c12d3a6e215f3188e7e2da90257a5449681dd"),
                     ("ud6/en-lines-dev.conllu", "3aabd1f843517fb615c8760c316a76125af2fff01c59b9a4049fe7c393891d2b")]},
    # UD_German-HDT (train-b-1), UD_English-ESLSpok (train), CTeTex (test), LittlePrince (test) and ParTUT (dev), tag r2.17.
    "test7": {"de": [("ud7/de-hdt-train-b-1.conllu", "fe976489b470bde4b039720e1a38c7ace068fb116b47041a07732df433d14fab")],
              "en": [("ud7/en-eslspok-train.conllu", "2d98d2a9520fbc9e20154ab0b51bb688d704c3c59b0e9ae09d82df0a4b1c6330"),
                     ("ud7/en-ctetex.conllu", "e27196f964a4963a0f8404cdf821e4d9cc671d1aa19ebf5e262d66d7d4800231"),
                     ("ud7/en-littleprince.conllu", "e3b948aa0e7ae9bb2ba74a9005716a514f041abde35fa74b61374a5e5a8912a5"),
                     ("ud7/en-partut-dev.conllu", "19eabe0b778c257ad5b6fbf1464f94888a55db542aa95dcddbebff432ba3175a")]},
    # UD_German-LIT (test, the only part), UD_English-CHILDES (dev) and ESLSpok (dev, test), tag r2.17. CHILDES test was
    # used by test8d, ESLSpok train by test7; these files are new to every Satz panel.
    "test10s": {"de": [("ud10/de-lit-test.conllu", "b28e14cb80b64b2ebfa04b478a245af14523cb71c41fd68bf8e5cf6310f42256")],
                "en": [("ud10/en-childes-dev.conllu", "50233b8123256b2910b6adbf5abcaef8a58af9054affe9c95bbdc643fec87972"),
                       ("ud10/en-eslspok-dev.conllu", "7034c651d3deec369149139a75da31a61e673b9735ae88589695ab1d2d235000"),
                       ("ud10/en-eslspok-test.conllu", "7d3b37af353205dc3b2964937e7c511e7763cdca25ec9c830638a2540ffe04be")]},
    # After the review of the combined thresholds, for the combined thresholds chosen on dev: XQuAD de contexts (google-deepmind/xquad at
    # 7d30520) and the user turns of Taskmaster-2 restaurant-search and music (google-research-datasets/Taskmaster at d92cb6a).
    "test11s": {"de": [("t11/xquad.de.json", "990b5d746746ed65ed4702ea5f35f99ffa4e2f1c390c07d003642acd937916f9")],
                "en": [("t11/tm2-restaurant-search.json", "fb9735f89e7ebc7c877f976da4c30391af6a6277991b597c0755564657ff8f47"),
                       ("t11/tm2-music.json", "e5db60d6576fa010bef87a70a8b371d293d48cde8524c1d3ed7c3022f079d95d")]},
    # For the neural context at Space (touch_space_neural.py): the odd half of the Denglisch Reddit corpus (HaifaCLG/Denglisch at
    # 0910130, halves by the hash of context_bench.py; dev8 holds the even half) and the user turns of the test part of the
    # Schema-Guided Dialogue dataset (google-research-datasets/dstc8-schema-guided-dialogue at e852981, test/dialogues_001-034).
    "test12s": {"de": [("mixed.zip", "7f09a4f0d246130ce87b5c4e43eb66d4b6aa13a226895861de13468ee223e04b")],
                "en": [("t12/sgd", "7feacb4a7b6bd93cbaf81bcbc226380d20767b203276c475549978b3237898ba")]},
    # Shift-word check only (--split test13s): GermEval-2014 NER test (Wikipedia and news, CC BY 4.0; LFS file of
    # philipp-kohl/ner-datasets raw_data/germeval_14) and the WNUT-17 test part (leondz/emerging_entities_17, CC BY 4.0).
    # The entity tags mark names. New to every Satz panel.
    "test13s": {"de": [("t13/germeval14-test.tsv", "ec6e6adce5ed71cee119ae758e569ea4be54c6be5319b3b49dfcdcb05e51301b")],
                "en": [("t13/wnut17-test.conll", "2aa79b764e56ec9264a1b30fdd9b70195bd00ff400b62edd8f399d5f13c178f0")]},
    # For the second question of the Space decision (touch_space_clean.py): the dev part of GermEval-2014 NER and the dev and
    # train parts of WNUT-17, same repositories and licences as test13s (NER-de-dev.tsv, emerging.dev.conll, wnut17train.conll).
    # Typed as running words like dev, not as Shift words. New to every Satz panel.
    "test14s": {"de": [("t14/germeval14-dev.tsv", "2ffe8405acc6bb6111b62a88623aa1e1f2e6db16b77fc005c54163541807aa05")],
                "en": [("t14/wnut17-dev.conll", "e053b752b8155113ca66e7db08af5f2f5f43ab993694e4774f1ec5bad42312d8"),
                       ("t14/wnut17-train.conll", "731820e13f71af324c6b55a1575ec2ce59fbaa2a0806f8f0400b98d56cd6a7a5")]},
    # For swaps in the tap decoder (issue #61, TouchDecoder.swapped): the train part of GermEval-2014 NER (same repository and
    # licence as test13s, NER-de-train.tsv) and the user turns of the first Taskmaster-3 file (google-research-datasets/Taskmaster,
    # TM-3-2020/data/data_00.json, CC BY 4.0), each sentence once. Typed as running words like dev. New to every Satz panel.
    "test15s": {"de": [("t15/germeval14-train.tsv", "98682c21700e5bd7959ac361150679929e4af5d91e4dd7c379cc89133a810994")],
                "en": [("t15/tm3-00.json", "4edf97557e1aa7f654bf97994b5eae42653ef6d4f5e50136f7664d7e5cdff7b6")]},
    # For the typing language "English only" (--english): the user turns of the second Taskmaster-3 file (same repository and
    # licence, TM-3-2020/data/data_01.json at d92cb6a), each sentence once. English only; no German rows. New to every Satz panel.
    "test16s": {"de": [],
                "en": [("t16/tm3-01.json", "a4fef75ec7824bb3fb29b8afe9ed63f3354b81077bb9b6f58f2349bb60d660fc")]},
    # For the Shift gate (touch_space_shift.py): the test parts of WikiNEuRal (Babelscape/wikineural, data/wikineural/de and en,
    # test.conllu; Wikipedia sentences, index, token and entity tag per line; CC BY-NC-SA 4.0, only counted, never in the
    # repository). The entity tags mark names. Shift words only. New to every Satz panel.
    "test20s": {"de": [("t20/wikineural-de-test.conllu", "b1c57d8825bee42c707f0f804b41557ffc475f031ce5a0f25cd13c5a1604bf0d")],
                "en": [("t20/wikineural-en-test.conllu", "088187d12574de9120f31fce908ce3c626b349b6b93f20886d5351b936ed0849")]},
    # For the compounds read from lexicon parts (touch_space_compound.py): the train parts of WikiNEuRal (same repository and
    # licence as test20s, train.conllu). Shift words only. New to every Satz panel.
    "test22c": {"de": [("t22/wikineural-de-train.conllu", "831e0169aa7406a03f3f34ab5c0541541bccf75c6c527bfcffc5e9b4a9c30bab")],
                "en": [("t22/wikineural-en-train.conllu", "c4f02c600bf89e61992da16dabc3153f002891cd9cceb1a76a4df70674e5bdd2")]},
    # For the rest of the gap on capitalized words (grossschreibung_rest.py): the German sentences of Mozilla Common Voice
    # (common-voice/common-voice at 7bcc6ce7, server/data/de/sentence-collector.txt, CC0), one per line, each once. German only.
    "test23u": {"de": [("t23/cv-de-sentence-collector.txt", "de6bd33fc5742350690fa4be6197aafd9be2c6c9fe4b70b8c5c8670971acc117")], "en": []},
    # For the correction before punctuation (punct_replay.py, issue #179): the validation parts of WikiNEuRal (same repository and
    # licence as test20s, val.conllu) and the user turns of the fifth Taskmaster-3 file (TM-3-2020/data/data_04.json, CC BY 4.0),
    # each sentence once. Only words a mark follows are typed. New to every Satz panel.
    "test21m": {"de": [("t21/wikineural-de-val.conllu", "061e57750c6a93d95f43bb85d9010cfdcb64c1e1c7dcac76ee7a9bddf0dfc3ab")],
                "en": [("t21/wikineural-en-val.conllu", "d5c2bbcbfd7092ab46057befabe071ee8c68b5b3a0623ca319874c019b6d560d"),
                       ("t21/tm3-04.json", "17d8deb3bc6c3551c564cb9003a47202a835e011477b1e3c81711b083bf4064b")]},
    # For Satz-Check (plan A1, a1_replay.py on tipp_zwilling.py sets): the first 5,000 articles of the Wiki-40B German validation
    # shard 00001-of-00002 (TFDS 1.3.0, CC BY-SA 3.0, only counted, never stored; shard 00000 is context_bench.py's test27c) and the
    # user turns of the ninth Taskmaster-3 file (TM-3-2020/data/data_08.json at d92cb6a, CC BY 4.0), each sentence once.
    "test28a": {"de": [("t28/wiki-val-1.tfrecord", "c98cc35ec2c72bed5aa4f42a47341575cb568278c42e3630cd2388eefc4bf19f")],
                "en": [("t28/tm3-08.json", "c2718197cedfb1ff7b830492ddbdc36c213ac98c83ba974ff0ea0eeeffdfe9b5")]},
    # B1 calibration (docs/research/b1-kalibrierung-voranmeldung.md), German only, made by konform/heldout_conllu.py: test29b from the
    # Betsentiment German tweets (MIT), test29w from Wiki-40B German train shard 00000-of-00064 (CC BY-SA 3.0, only counted).
    "test29b": {"de": [("t29/tweets.conllu", "7d20599205e1be925f96fad0034f61cd4f54f9c037f7dbab7740a34e74747b6a")], "en": []},
    "test29w": {"de": [("t29/wiki.conllu", "405d8f97554c0c74bd05f3d35dba84d4f32e0b60c0fa96c207b2b4d5054c1070")], "en": []},
}
WRITERS = {"dev": bench.WRITERS["dev"], "test6": bench.WRITERS["test5"], "test7": bench.WRITERS["test5"], "test10s": bench.WRITERS["test5"], "test11s": bench.WRITERS["test5"],
           "test12s": bench.WRITERS["test5"], "test13s": bench.WRITERS["test5"], "test14s": bench.WRITERS["test5"],
           "test15s": bench.WRITERS["test5"], "test16s": bench.WRITERS["test5"], "test20s": bench.WRITERS["test5"], "test21m": bench.WRITERS["test5"],
           "test22c": bench.WRITERS["test5"], "test23u": bench.WRITERS["test5"], "test28a": bench.WRITERS["test5"],
           "test29b": bench.WRITERS["test5"], "test29w": bench.WRITERS["test5"]}
WORDS_PER_LANG = {"dev": 30000, "test6": 15000, "test7": 15000, "test10s": 15000, "test11s": 15000, "test12s": 15000, "test13s": 15000, "test14s": 15000, "test15s": 15000, "test16s": 15000, "test20s": 15000, "test22c": 30000, "test23u": 30000}
SWAP = .002
SALT = "satz-touch-space-2026-11-30:"
FEATURES = ("spatial", "missing", "extra", "swap", "edits", "prior", "context", "margin", "known", "literal_margin",
            "literal_context", "wordlike", "compound", "length", "tail", "head", "first", "literal_spatial")

HARNESS = """package ink.satz;
import java.nio.file.*;
import java.util.*;
public class RepairReplay {
    public static void main(String[] args) throws Exception {
        try(Predictor predictor=new Predictor(new android.content.Context())){
            SpaceCorrection model=predictor.spellModel();
            for(String row:Files.readAllLines(Path.of(args[0]))){
                String[] f=row.split("\\t",-1);
                boolean german=f[0].equals("de"),auto=f.length>4&&f[4].equals("1");
                List<float[]> taps=new ArrayList<>();
                if(!f[3].isEmpty())for(String q:f[3].split(";")){
                    if(q.equals("-")){taps.add(null);continue;}
                    String[] xy=q.split(",");taps.add(new float[]{Float.parseFloat(xy[0]),Float.parseFloat(xy[1])});
                }
                long start=System.nanoTime();
                CALL
                System.out.println(out+"\\t"+(System.nanoTime()-start));
            }
        }
    }
}
"""
LETTERS = 'String fixed=model.correct(f[1],german,auto,Collections.emptySet(),f[2]);String out=fixed==null?"-":fixed;'
TAPS = 'String fixed=model.correct(f[1],german,auto,Collections.emptySet(),f[2],null,taps,false);String out=fixed==null?"-":fixed;'
# --neural: the neural context model runs for each history before the word is timed, as on the prediction worker in the app
# (it runs when the previous word is finished); the Space decision then finds its word shares (touch_space_neural.py).
NEURAL_HARNESS = HARNESS.replace("SpaceCorrection model=predictor.spellModel();", """SpaceCorrection model=predictor.spellModel();
            predictor.enableNeural(new android.content.Context());
            if(!predictor.neural())throw new IllegalStateException("neural context model did not load");""").replace(
    "long start=System.nanoTime();", "predictor.context(f[2]);\n                long start=System.nanoTime();")
# The gate inputs of every word the released rules do not settle on their own, for fitting (dev only).
INPUTS = """double[] v=new double[SpaceCorrection.FEATURES];String w=model.gateInputs(f[1],german,false,taps,f[2],v);String out="-";
                if(w!=null){StringBuilder b=new StringBuilder(w);for(double x:v)b.append(' ').append(x);out=b.toString();}"""


def plain(name, digest, unique=False):
    """Sentences of a JSON source without treebank annotation: XQuAD contexts or Taskmaster-2 user turns.

    Split at sentence punctuation, tokens are runs of letters (with inner apostrophes) or single other characters.
    Without part-of-speech tags no token counts as a name or a foreign word, and none is marked as a typo.
    Repeated sentences are kept for test11s, which is frozen with them (a sixth of its English rows are copies); test15s
    (Taskmaster-3, speaker "user") drops them (unique).
    """
    data = json.loads(bench.read(name, digest).read_text(encoding="utf-8"))
    if isinstance(data, dict):  # XQuAD
        texts = [p["context"] for article in data["data"] for p in article["paragraphs"]]
    else:  # Taskmaster-2
        texts = [u["text"] for conversation in data for u in conversation["utterances"] if u["speaker"].upper() == "USER"]
    out, seen = [], set()
    for text in texts:
        for part in re.split(r"(?<=[.!?])\s+|\n", text):
            tokens = re.findall(r"[^\W\d_]+(?:['’][^\W\d_]+)*|\S", part)
            if tokens and not (unique and " ".join(tokens) in seen):
                seen.add(" ".join(tokens))
                out.append([(t, "_", False, False) for t in tokens])
    return out


def wiki40b(name, digest, articles=5000):
    """Sentences of the first articles of a Wiki-40B TFRecord, split and tokenized as plain() does, each sentence once.
    No TensorFlow: records are length-prefixed Example protos whose text feature marks paragraphs with _START_PARAGRAPH_
    (the reader of context_bench.py's test27c). Without tags no token counts as a name."""
    data, pos, out, seen = bench.read(name, digest).read_bytes(), 0, [], set()
    while pos + 12 <= len(data) and articles > 0:
        size = int.from_bytes(data[pos:pos + 8], "little")
        record = data[pos + 12:pos + 12 + size].decode("utf-8", "ignore")
        pos += 16 + size
        articles -= 1
        for paragraph in record.split("_START_PARAGRAPH_\n")[1:]:
            text = re.split(r"\n_START_|\x12|\x1a", paragraph)[0].replace("_NEWLINE_", "\n")
            for part in re.split(r"(?<=[.!?])\s+|\n", text):
                tokens = re.findall(r"[^\W\d_]+(?:['’][^\W\d_]+)*|\S", part)
                if tokens and " ".join(tokens) not in seen:
                    seen.add(" ".join(tokens))
                    out.append([(t, "_", False, False) for t in tokens])
    return out


def denglisch_odd(name, digest):
    """The half of the Denglisch sentences (at least four tokens) that context_bench.py leaves unused."""
    import context_bench
    groups = collections.defaultdict(list)
    with zipfile.ZipFile(bench.read(name, digest)) as archive:
        for r in csv.DictReader(io.TextIOWrapper(archive.open("Manu_corpus_collapsed.csv"), encoding="utf-8")):
            groups[r["source"], r["sen_id"], r["sen_num"]].append(r["token"])
    return [[(t, "_", False, False) for t in tokens] for key, tokens in groups.items()
            if hashlib.sha256((context_bench.SALT + "|".join(key)).encode()).digest()[0] % 2 == 1 and len(tokens) >= 4]


def dialogues(name, digest):
    """User turns of Schema-Guided Dialogue files (one hash over the sorted files), split as plain() does, each sentence once."""
    files = sorted((base.CACHE / name).glob("dialogues_*.json"))
    if hashlib.sha256(b"".join(f.read_bytes() for f in files)).hexdigest() != digest:
        raise ValueError(f"unexpected contents of {name}")
    out, seen = [], set()
    for f in files:
        for dialogue in json.loads(f.read_text(encoding="utf-8")):
            for turn in dialogue["turns"]:
                if turn["speaker"] != "USER":
                    continue
                for part in re.split(r"(?<=[.!?])\s+|\n", turn["utterance"]):
                    tokens = re.findall(r"[^\W\d_]+(?:['’][^\W\d_]+)*|\S", part)
                    if tokens and " ".join(tokens) not in seen:
                        seen.add(" ".join(tokens))
                        out.append([(t, "_", False, False) for t in tokens])
    return out


def tagged(name, digest):
    """Sentences of a named-entity file (GermEval-2014, WNUT-17 or WikiNEuRal): a token per line, its tag in the next column,
    blank lines between sentences (GermEval-2014 and WikiNEuRal with the token's index first). A token inside an entity
    counts as a name; nothing is marked as a typo or foreign."""
    out, words = [], []
    for line in bench.read(name, digest).read_text(encoding="utf-8").splitlines():
        cells = line.split("\t")
        if name.endswith(".tsv"):
            if line.startswith("#"):
                continue
            cells = cells[1:]
        elif name.startswith(("t20/", "t21/", "t22/")):
            cells = cells[1:]
        if not line.strip():
            if words: out.append(words)
            words = []
        elif len(cells) >= 2:
            words.append((cells[0], "PROPN" if cells[1] != "O" else "X", False, False))
    if words: out.append(words)
    return out


def sentences(split, lang):
    out = []
    for name, digest in SOURCES[split][lang]:
        if name.endswith(".zip"):
            out.extend(denglisch_odd(name, digest))
            continue
        if name == "t12/sgd":
            out.extend(dialogues(name, digest))
            continue
        if name.startswith("t23/"):
            seen = set()
            for line in bench.read(name, digest).read_text(encoding="utf-8").splitlines():
                tokens = re.findall(r"[^\W\d_]+(?:['’][^\W\d_]+)*|\S", line)
                if tokens and " ".join(tokens) not in seen:
                    seen.add(" ".join(tokens))
                    out.append([(t, "_", False, False) for t in tokens])
            continue
        if name.endswith(".tfrecord"):
            out.extend(wiki40b(name, digest))
            continue
        if name.endswith(".json"):
            out.extend(plain(name, digest, unique=name.startswith(("t15/", "t16/", "t21/", "t28/"))))
            continue
        if name.startswith(("t13/", "t14/", "t20/", "t21/", "t22/")) or name.endswith(".tsv"):
            out.extend(tagged(name, digest))
            continue
        words = []
        for line in bench.read(name, digest).read_text(encoding="utf-8").splitlines():
            if not line.strip():
                if words: out.append(words)
                words = []
            elif re.match(r"^\d+\t", line):
                cells = line.split("\t")
                words.append((cells[1], cells[3], "Typo=Yes" in cells[5], "Foreign=Yes" in cells[5]))
        if words: out.append(words)
    return sorted(out, key=lambda s: hashlib.sha256((SALT + " ".join(w[0] for w in s)).encode()).digest())


def type_word(word, geo, pool, scale, rng):
    letters = list(word)
    i = 0
    while i + 1 < len(letters):  # two taps in the wrong order
        if letters[i] != letters[i + 1] and rng.random() < SWAP:
            letters[i], letters[i + 1] = letters[i + 1], letters[i]
            i += 1
        i += 1
    return bench.type_word("".join(letters), geo, pool, scale, rng)


def panel(split, pools=None):
    """Running words of real sentences. Each sentence is typed by one writer under each condition."""
    pools = pools or bench.offsets(WRITERS[split])
    rows = []
    for lang in ("de", "en"):
        geo, count = bench.Geometry(lang), 0
        for sentence in sentences(split, lang):
            if count >= WORDS_PER_LANG[split]:
                break
            seed = SALT + lang + " ".join(w[0] for w in sentence)
            writer = sorted(pools)[int(hashlib.sha256(seed.encode()).hexdigest(), 16) % len(pools)]
            history = []
            for token, upos, typo, foreign in sentence:
                word = token.lower()
                if not typo and re.fullmatch(r"[a-zäöüß]+", word) and len(word) <= 24 and (lang == "de" or not bench.LITERAL & set(word)):
                    for condition, scale in bench.CONDITIONS.items():
                        rng = random.Random(seed + condition + str(len(history)))
                        typed, taps = type_word(word, geo, pools[writer], scale, rng)
                        rows.append(dict(lang=lang, condition=condition, target=word, typed=typed, taps=taps, name=upos == "PROPN",
                                         foreign=foreign, block=len(rows) // 800, history=bench.context_of(" ".join(history))))
                    count += 1
                history.append(token)
    return rows


def misspelled(pools=None):
    """Real English misspellings (crate-ci typos, the 4,000 pairs of spelling_external.py) typed with real tap noise.

    A dev-type check that the gate keeps the released repairs of spelling errors that are not touch slips: the
    writer taps the misspelling. Conditions "typo-*" hold the misspellings, "word-*" the correct spellings, both
    under the two noise levels; no sentence context. "exact" rows are those whose taps all hit the aimed letters.
    """
    import csv
    import spelling_external
    pools = pools or bench.offsets(WRITERS["dev"])
    source = bench.read("042/words.csv", spelling_external.EXPECTED)
    pairs = []
    with source.open(encoding="utf-8", newline="") as stream:
        for row in csv.reader(stream):
            if len(row) == 2 and all(re.fullmatch(r"[a-z]{3,24}", w) for w in row) and row[0] != row[1]:
                pairs.append((hashlib.sha256(row[0].encode()).digest(), row[0], row[1]))
    geo, rows = bench.Geometry("en"), []
    for _, typo, target in sorted(pairs)[:4000]:
        for condition, scale in bench.CONDITIONS.items():
            rng = random.Random(SALT + "crate" + typo + condition)
            pool = pools[sorted(pools)[rng.randrange(len(pools))]]
            for kind, aimed in (("typo", typo), ("word", target)):
                typed, taps = bench.type_word(aimed, geo, pool, scale, rng)
                rows.append(dict(lang="en", condition=f"{kind}-{condition}" + ("-exact" if typed == aimed else "-slipped"), target=target, typed=typed,
                                 taps=taps, name=False, foreign=False, block=0, history=""))
    return rows


# Short chat words, abbreviations and first names: rare valid words that often sit one key from a very frequent word.
CHAT = {"de": "sus amd mr yo tim msn ne nö jo ok hm lol omg bro sis uni bzw usw evtl jan ben max kai tom lea mia nee joa hä ach tja aso achso "
              "digga alter moin servus sry thx btw afk imo kp ka vllt iwie iwas nix nen nem".split(),
        "en": "sus amd mr yo tim msn onto lol omg bro sis btw afk imo idk tbh ngl smh brb gtg thx pls ur u r k ok hm nah yep yup nope tom jim "
              "sam bob dan ian amy eve".split()}


def chat(pools=None, draws=60, context=False):
    """Each CHAT word aimed at 60 times per condition by dev writers, without context; only the draws that hit every letter.

    A dev-type check of the harm for a writer who means the rare word: how many correctly tapped draws Space replaces.
    The list is a development aid (the stricter STRICT threshold was read off it), not a held-out set.
    With context ("chat-context") each draw follows the first one to eight words of a random dev sentence of its language,
    a hard case for the neural context: the rare word rarely fits a sentence of newspaper or web text.
    """
    pools = pools or bench.offsets(WRITERS["dev"])
    rows = []
    for lang, words in CHAT.items():
        geo = bench.Geometry(lang)
        heads = [[w[0] for w in sentence] for sentence in sentences("dev", lang)] if context else None
        for word in words:
            for condition, scale in bench.CONDITIONS.items():
                for draw in range(draws):
                    rng = random.Random(SALT + "chat" + lang + word + condition + str(draw))
                    typed, taps = bench.type_word(word, geo, pools[sorted(pools)[rng.randrange(len(pools))]], scale, rng)
                    if typed == word:
                        history = ""
                        if context:
                            head = heads[rng.randrange(len(heads))]
                            history = bench.context_of(" ".join(head[:rng.randint(1, min(8, len(head)))]))
                        rows.append(dict(lang=lang, condition=condition, target=word, typed=typed, taps=taps, name=False, foreign=False, block=0, history=history))
    return rows


def swaps(pools=None, per_lang=4000, split="dev"):
    """Swap check: words of dev sentences with one adjacent pair of letters swapped and every tap on its aimed key.

    A dev-type check like the Gboard comparison's group "dreher": every seventh dev sentence, one random swap per word of
    two or more letters (lower case a-z only), tapped by the dev writer of the sentence under the "normal" noise and
    redrawn up to 20 times until every tap hits its aimed letter. Not a held-out set.
    """
    pools = pools or bench.offsets(WRITERS[split])
    rows = []
    for lang in ("de", "en"):
        geo, count = bench.Geometry(lang), 0
        for sentence in sentences(split, lang)[::7]:
            if count >= per_lang:
                break
            seed = SALT + "swap" + lang + " ".join(w[0] for w in sentence)
            writer = sorted(pools)[int(hashlib.sha256(seed.encode()).hexdigest(), 16) % len(pools)]
            history = []
            for token, upos, typo, foreign in sentence:
                word = token.lower()
                pairs = [i for i in range(len(word) - 1) if word[i] != word[i + 1]]
                if not typo and re.fullmatch(r"[a-z]{2,24}", word) and pairs:
                    rng = random.Random(seed + str(len(history)))
                    i = rng.choice(pairs)
                    aimed = word[:i] + word[i + 1] + word[i] + word[i + 2:]
                    for _ in range(20):
                        typed, taps = bench.type_word(aimed, geo, pools[writer], 1.0, rng)
                        if typed == aimed:
                            rows.append(dict(lang=lang, condition="swap-short" if len(word) <= 3 else "swap-long", target=word, typed=typed, taps=taps,
                                             name=upos == "PROPN", foreign=foreign, block=0, history=bench.context_of(" ".join(history))))
                            count += 1
                            break
                history.append(token)
    return rows


def swap_slips(pools=None, per_lang=3000, split="dev"):
    """Swap-and-slip check (issue #61): words of dev sentences with one adjacent pair of letters swapped and exactly one
    other letter landing on a wrong key, every other tap on its aimed key.

    A dev-type check for the case the swap check leaves out: every seventh dev sentence from the sixth on (the swap check
    reads [::7], touch_multi.py forced [3::7]), one random swap per word of three or more letters (lower case a-z only),
    then one random other position whose tap is redrawn from the writer's own offsets under the "normal" noise until it lands
    on another letter key; all other taps are redrawn until they hit. Not a held-out set, except as "test15s-swapslip":
    the same draw on the sentences and writers of test15s (with "test15s-swap" for swaps()), measured once with it.
    """
    pools = pools or bench.offsets(WRITERS[split])
    rows = []
    for lang in ("de", "en"):
        geo, count = bench.Geometry(lang), 0
        for sentence in sentences(split, lang)[5::7]:
            if count >= per_lang:
                break
            seed = SALT + "swapslip" + lang + " ".join(w[0] for w in sentence)
            writer = sorted(pools)[int(hashlib.sha256(seed.encode()).hexdigest(), 16) % len(pools)]
            history = []
            for token, upos, typo, foreign in sentence:
                word = token.lower()
                pairs = [i for i in range(len(word) - 1) if word[i] != word[i + 1]]
                if not typo and re.fullmatch(r"[a-z]{3,24}", word) and pairs:
                    rng = random.Random(seed + str(len(history)))
                    i = rng.choice(pairs)
                    aimed = word[:i] + word[i + 1] + word[i] + word[i + 2:]
                    slip = rng.choice([j for j in range(len(word)) if j not in (i, i + 1)] or [None])
                    typed, taps = [], []
                    for j, c in enumerate(aimed):
                        cx, cy = geo.centre[c]
                        unit = geo.unit[[r for r, row in enumerate(geo.rows) if c in row][0]]
                        for _ in range(400):
                            dx, dy = rng.choice(pools[writer])
                            x, y = cx + dx * unit, cy + dy
                            letter = geo.hit(x, y)
                            if letter and (letter != c) == (j == slip):
                                typed.append(letter); taps.append((x, y)); break
                        else:
                            typed = None
                            break
                    if typed and slip is not None:
                        rows.append(dict(lang=lang, condition="swapslip-short" if len(word) <= 4 else "swapslip-long", target=word, typed="".join(typed),
                                         taps=taps, name=upos == "PROPN", foreign=foreign, block=0, history=bench.context_of(" ".join(history))))
                        count += 1
                history.append(token)
    return rows


def umlauts(pools=None, split="dev"):
    """Umlaut check (issue #60): words typed without the umlaut on the standard layout (fur for für), and words that are
    meant without one although an umlaut form exists (schon, waren, wurde; fur, under in English).

    Every seventh dev sentence from the third on ([2::7]; the swap check reads [::7], forced [3::7], swap-slip [5::7]).
    German words with ä, ö or ü are typed with the plain vowel ("umlaut-plain", target the umlaut word); German and
    English words without umlaut whose umlaut form (a to ä, o to ö, u to ü) is a lexicon word are typed as they stand
    ("umlaut-meant", target the word itself). Every tap on its aimed key, redrawn up to 20 times under the "normal" noise,
    so the check measures the umlaut decision alone. Tokens the treebank marks as typos are context only. Not a held-out set.
    """
    import struct
    with (ROOT / "app/assets/lex.pack").open("rb") as f:
        n, = struct.unpack(">I", f.read(4))
        lexicon = set()
        for _ in range(n):
            size, _ = struct.unpack(">H?", f.read(3))
            lexicon.add(f.read(size).decode("utf-8"))
    plain = str.maketrans("äöü", "aou")
    forms = {}
    for w in lexicon:
        if re.search("[äöü]", w):
            forms.setdefault(w.translate(plain), w)
    pools = pools or bench.offsets(WRITERS[split])
    rows = []
    for lang in ("de", "en"):
        geo = bench.Geometry(lang)
        for sentence in sentences(split, lang)[2::7]:
            seed = SALT + "umlaut" + lang + " ".join(w[0] for w in sentence)
            writer = sorted(pools)[int(hashlib.sha256(seed.encode()).hexdigest(), 16) % len(pools)]
            history = []
            for token, upos, typo, foreign in sentence:
                word = token.lower()
                aimed = word.translate(plain)
                kind = ("umlaut-plain" if lang == "de" and aimed != word and re.fullmatch(r"[a-zß]{3,24}", aimed) and "ß" not in aimed
                        else "umlaut-meant" if aimed == word and re.fullmatch(r"[a-z]{3,24}", word) and word in forms else None)
                if not typo and kind:
                    rng = random.Random(seed + str(len(history)))
                    for _ in range(20):
                        typed, taps = bench.type_word(aimed, geo, pools[writer], 1.0, rng)
                        if typed == aimed:
                            rows.append(dict(lang=lang, condition=kind, target=word, typed=typed, taps=taps, name=upos == "PROPN",
                                             foreign=foreign, block=0, history=bench.context_of(" ".join(history))))
                            break
                history.append(token)
    return rows


def shifted(split="dev", pools=None):
    """Shift check: capitalized words in the middle of a sentence, typed with Shift (the first letter upper case).

    Every token after the first of a sentence that is written as one capital and lower-case letters (German nouns,
    names, English names) is typed like the main panel (real tap noise, conditions "normal" and "fuzzy", swaps), then
    the first typed letter is upper-cased as Shift would; autoCapital stays false, as in SatzIME for a manual Shift.
    Targets are compared in lower case. PROPN tokens count as names, the main risk: a correctly typed name the lexicon
    lacks must stay. A dev-type check on dev sentences (every other one, so the rows stay near 2 x 15,000); test20s reads
    every other sentence too and leaves the rest to capitals(), test22c likewise.
    """
    pools = pools or bench.offsets(WRITERS[split])
    rows = []
    for lang in ("de", "en"):
        geo, count = bench.Geometry(lang), 0
        for sentence in sentences(split, lang)[::2 if split in ("dev", "test20s", "test22c", "test23u") else 1]:
            if count >= WORDS_PER_LANG[split] // 2:
                break
            seed = SALT + "shift" + lang + " ".join(w[0] for w in sentence)
            writer = sorted(pools)[int(hashlib.sha256(seed.encode()).hexdigest(), 16) % len(pools)]
            history = []
            for token, upos, typo, foreign in sentence:
                word = token.lower()
                if (history and not typo and re.fullmatch(r"[A-ZÄÖÜ][a-zäöüß]+", token) and len(word) <= 24
                        and (lang == "de" or not bench.LITERAL & set(word))):
                    for condition, scale in bench.CONDITIONS.items():
                        rng = random.Random(seed + condition + str(len(history)))
                        typed, taps = type_word(word, geo, pools[writer], scale, rng)
                        if typed:
                            rows.append(dict(lang=lang, condition=condition, target=word, typed=typed[0].upper() + typed[1:], taps=taps,
                                             name=upos == "PROPN", foreign=foreign, block=len(rows) // 800, history=bench.context_of(" ".join(history)),
                                             sentence=hashlib.sha256(seed.encode()).hexdigest()[:16]))
                    count += 1
                history.append(token)
    return rows


CAPITAL_KINDS = ("clean", "strong", "swap", "swapslip", "umlaut", "umlaut-meant")


def capitals(split="dev", per_group=2500):
    """Capital checks (gap to Gboard on capitalized words, gbv2 in docs/research/gboard-vergleich-0.8.4.md): words written with a
    capital, typed with a planted mistake of the kinds the Gboard comparison counts, on the odd dev sentences (the Shift check
    reads the even ones).

    Two places: "shift-*" for a capitalized word after the first of a sentence (German nouns, names), typed with Shift
    (first letter upper case, autoCapital false); "start-*" for the first word of a sentence, typed after the automatic
    capital (first letter upper case, autoCapital true). Kinds, every other tap on its aimed key under the "normal" noise:
      clean         the word as it stands (a replacement is a false one; PROPN counts as a name)
      strong        five letters or more, letters 1, 2 and 4 on another letter key
      swap          two neighbouring letters swapped
      swapslip      swapped as above and exactly one other letter on another key
      umlaut        German word with a/o/u for its umlaut (Schulgebaude for Schulgebäude)
      umlaut-meant  a word without umlaut whose umlaut form is a lexicon word too (Mutter, Mütter), typed as it stands
    Taps are redrawn from the writer's own offsets (as touch_multi.py forced) until each lands where it should.
    A dev-type check, not a held-out set; at most per_group words per kind, place and language.
    """
    import struct
    with (ROOT / "app/assets/lex.pack").open("rb") as f:
        n, = struct.unpack(">I", f.read(4))
        lexicon = set()
        for _ in range(n):
            size, _ = struct.unpack(">H?", f.read(3))
            lexicon.add(f.read(size).decode("utf-8"))
    plain = str.maketrans("äöü", "aou")
    twins = {w.translate(plain) for w in lexicon if re.search("[äöü]", w)}
    pools = bench.offsets(WRITERS[split])
    rows, counts = [], collections.Counter()

    def tapped(word, wrong, geo, pool, rng):
        typed, taps = [], []
        for i, c in enumerate(word):
            cx, cy = geo.centre[c]
            unit = geo.unit[[r for r, row in enumerate(geo.rows) if c in row][0]]
            for _ in range(400):
                dx, dy = rng.choice(pool)
                x, y = cx + dx * unit, cy + dy
                letter = geo.hit(x, y)
                if letter and (letter != c) == (i in wrong):
                    typed.append(letter); taps.append((x, y)); break
            else:
                return None, None
        return "".join(typed), taps

    for lang in ("de", "en"):
        geo = bench.Geometry(lang)
        for sentence in sentences(split, lang)[1::2]:
            seed = SALT + "capitals" + lang + " ".join(w[0] for w in sentence)
            writer = sorted(pools)[int(hashlib.sha256(seed.encode()).hexdigest(), 16) % len(pools)]
            history = []
            for token, upos, typo, foreign in sentence:
                place = "shift" if history else "start"
                word = token.lower()
                if not typo and re.fullmatch(r"[A-ZÄÖÜ][a-zäöü]+", token) and len(word) <= 24 and (lang == "de" or not bench.LITERAL & set(word)):
                    for kind in CAPITAL_KINDS:
                        if counts[place, kind, lang] >= per_group:
                            continue
                        rng = random.Random(seed + kind + str(len(history)))
                        umlaut = bool(re.search("[äöü]", word))
                        aimed, wrong = word, ()
                        if kind == "umlaut":
                            if lang != "de" or not umlaut or len(word) < 3:
                                continue
                            aimed = word.translate(plain)
                        elif umlaut:
                            continue
                        elif kind == "umlaut-meant":
                            if word not in twins or len(word) < 3:
                                continue
                        elif kind == "strong":
                            if len(word) < 5:
                                continue
                            wrong = (0, 1, 3)
                        elif kind in ("swap", "swapslip"):
                            pairs = [i for i in range(len(word) - 1) if word[i] != word[i + 1]]
                            if not pairs or len(word) < (3 if kind == "swapslip" else 2):
                                continue
                            i = rng.choice(pairs)
                            aimed = word[:i] + word[i + 1] + word[i] + word[i + 2:]
                            if kind == "swapslip":
                                wrong = (rng.choice([j for j in range(len(word)) if j not in (i, i + 1)]),)
                        typed, taps = tapped(aimed, wrong, geo, pools[writer], rng)
                        if typed:
                            counts[place, kind, lang] += 1
                            rows.append(dict(lang=lang, condition=f"{place}-{kind}", target=word, typed=typed[0].upper() + typed[1:], taps=taps,
                                             name=upos == "PROPN", foreign=foreign, block=0, history=bench.context_of(" ".join(history)), auto=place == "start",
                                             sentence=hashlib.sha256(seed.encode()).hexdigest()[:16]))
                history.append(token)
    return rows


def serialize(row):
    geo = bench.Geometry(row["lang"])
    width = len(geo.rows[0])
    parts = []
    for tap in row["taps"]:
        if isinstance(tap, str):
            parts.append("-")
            continue
        x, y = tap
        r = min(2, max(0, int(y // 1)))
        parts.append(f"{x / width:.4f},{y - r:.4f}")
    return ";".join(parts)


def configure(name, code, config):
    """Thresholds of one gate class replaced as config says ({"SpaceGateContext.THRESHOLD": 0.95, ...}); each must occur once."""
    for key, value in (config or {}).items():
        cls, field = key.split(".")
        if cls != name:
            continue
        code, changed = re.subn(rb"(?<![A-Z_])" + field.encode() + rb"=[0-9.]+", f"{field}={value}".encode(), code)
        if changed != 1:
            raise ValueError(f"{key} found {changed} times")
    return code


def replay(rows, ref, call, gate=None, neural=False, clean=None, english=False, config=None):
    """One output line per row: the call's result and its host time in nanoseconds. gate = (strict, threshold) or None.
    neural runs the neural context model for each row's history first (outside the timed part).
    clean = (FALSE_COST, WRONG_COST) for SpaceGateClean instead of its own, or None. english loads the lexicon for the
    typing language "English only" (Predictor(context, true)). config replaces gate thresholds by name (configure()), for the
    B1 candidates (konform.py)."""
    with tempfile.TemporaryDirectory() as temp:
        tmp = Path(temp)
        path = tmp / "panel.tsv"
        path.write_text("".join(f"{r['lang']}\t{r['typed']}\t{r['history']}\t{serialize(r)}" + ("\t1" if r.get("auto") else "") + "\n" for r in rows), encoding="utf-8")
        for name in ("TouchDecoder", "LetterGeometry", "SpaceGate", "SpaceGateContext", "SpaceGateClean", "SpaceGateCleanContext", "ShiftGate", "ShiftGateContext", "CompoundGate", "TouchModel"):
            source = ROOT / base.SRC / (name + ".java")
            if ref:
                code = subprocess.run(["git", "show", f"{ref}:{(base.SRC / (name + '.java')).as_posix()}"], cwd=ROOT, capture_output=True).stdout
            else:
                code = source.read_bytes() if source.exists() else b""
            if code and gate and name == "SpaceGate":
                capital = b",CAPITALIZED=" in code
                code, changed = re.subn(rb"static final double THRESHOLD=[0-9.]+,STRICT=[0-9.]+(,CAPITALIZED=[0-9.]+)?;",
                                        (f"static final double THRESHOLD={gate[1]},STRICT={gate[0]}"
                                         + (f",CAPITALIZED={gate[2] if len(gate) > 2 else gate[0]}" if capital else "") + ";").encode(), code)
                if changed != 1:
                    raise ValueError("SpaceGate thresholds not found")
            if code and clean and name == "SpaceGateClean":
                code, changed = re.subn(rb"static final double FALSE_COST=[0-9.]+,WRONG_COST=[0-9.]+;",
                                        f"static final double FALSE_COST={clean[0]},WRONG_COST={clean[1]};".encode(), code)
                if changed != 1:
                    raise ValueError("SpaceGateClean costs not found")
            if code and config:
                code = configure(name, code, config)
            if code:
                (tmp / source.name).write_bytes(code)
        unknown = {k.split(".")[0] for k in (config or {})} - {"SpaceGate", "SpaceGateContext", "SpaceGateClean", "SpaceGateCleanContext",
                                                              "ShiftGate", "ShiftGateContext", "CompoundGate"}
        if unknown:
            raise ValueError(f"no gate class {unknown}")
        harness = (NEURAL_HARNESS if neural else HARNESS).replace("CALL", call)
        if english:
            harness = harness.replace("new Predictor(new android.content.Context())", "new Predictor(new android.content.Context(),true)")
        return [line.split("\t") for line in base.run_panel(tmp, path, harness, ref)]


def aggregate(rows, before, after):
    groups = collections.defaultdict(collections.Counter)
    slow = collections.defaultdict(list)
    for row, b, a in zip(rows, before, after, strict=True):
        target, typed = row["target"], row["typed"].lower()  # lower case except in the Shift check
        clean = typed == target
        for key in (f"{row['condition']}-{row['lang']}", f"{row['condition']}-all", "all"):
            g = groups[key]
            g["words"] += 1
            g["clean" if clean else "mistyped"] += 1
            if clean:
                g["clean_names"] += row["name"]
                g["clean_foreign"] += row["foreign"]
            for side, out in (("baseline", b), ("candidate", a)):
                slow[key, side].append(int(out[1]))
                fixed = None if out[0] == "-" else out[0].lower()
                g[f"{side}_right_after_space"] += (fixed or typed) == target
                if clean:
                    g[f"{side}_false_on_clean"] += fixed is not None
                    g[f"{side}_false_on_clean_names"] += fixed is not None and row["name"]
                    g[f"{side}_false_on_clean_foreign"] += fixed is not None and row["foreign"]
                else:
                    g[f"{side}_repaired"] += fixed == target
                    g[f"{side}_wrong_word_for_mistyped"] += fixed is not None and fixed != target
            fb, fa = (None if o[0] == "-" else o[0].lower() for o in (b, a))
            if not clean:
                g["gained"] += fa == target and fb != target
                g["lost"] += fb == target and fa != target
    result = {}
    for key in sorted(groups):
        g = dict(sorted(groups[key].items()))
        for side in ("baseline", "candidate"):
            ts = sorted(slow[key, side])
            g[f"{side}_space_host_p95_ms"] = round(ts[int(.95 * (len(ts) - 1))] / 1e6, 3)
            g[f"{side}_false_per_1000_clean"] = round(1000 * g.get(f"{side}_false_on_clean", 0) / max(1, g.get("clean", 0)), 2)
            g[f"{side}_wrong_words_per_1000"] = round(1000 * (g.get(f"{side}_false_on_clean", 0) + g.get(f"{side}_wrong_word_for_mistyped", 0)) / g["words"], 2)
        result[key] = g
    return result


def panel_hash(rows):
    text = "".join(f"{r['lang']}\t{r['condition']}\t{r['typed']}\t{r['target']}\n" for r in rows)
    return hashlib.sha256(text.encode()).hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--split", choices=[*SOURCES, "crate", "chat", "chat-context", "swap", "swap-slip", "test15s-swap", "test15s-swapslip", "umlaut", "test15s-umlaut", "shift", "capitals", "test20s-capitals"], required=True)
    parser.add_argument("--baseline", required=True)
    parser.add_argument("--taps-baseline", action="store_true", help="replay the baseline with tap positions too")
    parser.add_argument("--gate", help="STRICT,THRESHOLD[,CAPITALIZED] for the candidate side instead of SpaceGate's own")
    parser.add_argument("--clean", help="FALSE_COST,WRONG_COST for the candidate side instead of SpaceGateClean's own, or off")
    parser.add_argument("--neural", action="store_true", help="run the neural context model before each word on the candidate side")
    parser.add_argument("--neural-baseline", action="store_true", help="with --neural: on the baseline side too (a baseline that has the neural Space context)")
    parser.add_argument("--english", action="store_true", help="candidate side with the typing language English only; only the English rows are replayed")
    parser.add_argument("--keep-german", action="store_true", help="with --english: replay the German rows too (German words typed by someone who chose English only)")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    gate = tuple(float(v) for v in args.gate.split(",")) if args.gate else None
    clean = ("Double.POSITIVE_INFINITY", 0.) if args.clean == "off" else tuple(float(v) for v in args.clean.split(",")) if args.clean else None
    rows = misspelled() if args.split == "crate" else chat() if args.split == "chat" else chat(context=True) if args.split == "chat-context" else swaps() if args.split == "swap" else swap_slips() if args.split == "swap-slip" else swaps(split="test15s") if args.split == "test15s-swap" else swap_slips(split="test15s") if args.split == "test15s-swapslip" else umlauts() if args.split == "umlaut" else umlauts(split="test15s") if args.split == "test15s-umlaut" else shifted() if args.split == "shift" else capitals() if args.split == "capitals" else shifted(args.split) if args.split in ("test13s", "test20s") else capitals("test20s") if args.split == "test20s-capitals" else panel(args.split)
    if args.english and not args.keep_german:
        rows = [r for r in rows if r["lang"] == "en"]
    before = replay(rows, args.baseline, TAPS if args.taps_baseline else LETTERS, None, args.neural and args.neural_baseline)
    after = replay(rows, None, TAPS, gate, args.neural, clean, args.english)
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    dirty = bool(subprocess.check_output(["git", "status", "--porcelain", "app/src"], cwd=ROOT, text=True).strip())
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(dict(
        split=args.split, baseline=args.baseline, candidate_languages=("English only" + (", German rows kept" if args.keep_german else "")) if args.english else "German and English", baseline_side=("taps" if args.taps_baseline else "letters") + (" + neural" if args.neural and args.neural_baseline else ""),
        candidate_gate=dict(zip(("strict", "threshold", "capitalized"), gate)) if gate else "as in SpaceGate.java",
        candidate_clean=("off" if args.clean == "off" else dict(zip(("false_cost", "wrong_cost"), clean))) if clean else "as in SpaceGateClean.java", candidate_parent=head, worktree_dirty=dirty, writers=WRITERS.get(args.split.split("-")[0], WRITERS["dev"]),
        words_per_language=WORDS_PER_LANG.get(args.split), swap_rate=SWAP if args.split in SOURCES or args.split == "shift" else 0, context="candidate: n-gram share and the neural context model's shares for the same history" if args.neural else "n-gram share only (as SpaceCorrection uses it), no neural scorer",
        layout="Satz LetterGeometry, QWERTZ (de, no umlaut keys) / QWERTY (en), typed in lower case" + (" (Shift check: first letter upper case, autoCapital false)" if args.split in ("shift", "test13s", "test20s") else ""),
        panel_sha256=panel_hash(rows), groups=aggregate(rows, before, after)), indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()

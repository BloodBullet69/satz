# Contributing to Satz

Thank you for helping. Satz is a small project with one maintainer, so please keep reports focused.

## Reporting a problem

Open an issue with:

- the Satz version (Settings › About) and your Android version and phone model,
- the app you typed in and the kind of field (chat, e-mail, search, password …),
- what you did, what you expected and what happened.

**Never include text you typed, clipboard contents, words from your personal dictionary or screenshots that show private messages.** Describe the problem with a made-up example instead, for example "typing *teh* in a chat field did not become *the*".

## Ideas

Ideas are welcome as issues. Satz stays offline: features that need a network connection, accounts, telemetry or cloud services will not be added.

## Pull requests

Small, focused pull requests are easiest to review. Please describe the behaviour before and after and how you checked it. Pull requests, measurements and design papers mark claims with an evidence level:

| Level | Meaning |
| --- | --- |
| **G** | seen on a real phone |
| **E** | checked on the emulator (test or result file) |
| **R** | desktop replay or benchmark (data set, n, commit) |
| **K** | compiled or statically checked |
| **T** | reasoned from the code only |
| **U** | not checked |

Changes to correction or prediction need a paired measurement against the current version on held-out data; [docs/RESEARCH.md](docs/RESEARCH.md) and [docs/research](docs/research) show how measurements are done. The keyboard's look (keys, suggestion strip, toolbar) is deliberately stable and changes only after discussion in an issue.

The maintainer works with AI assistance when reviewing and answering. By contributing you agree that your contribution is licensed under the [GPL-3.0](LICENSE).

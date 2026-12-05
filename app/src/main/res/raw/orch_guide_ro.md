# Orchestratorul AntiGem — ghid de utilizare

Acest panou este locul unde conduci orchestrarea: tabloul de sarcini, comenzile, rosterul de
agenți și modelele, runner-ul și agenții din aplicație. Tot ce apare aici rulează prin CLI-ul
`orch` publicat în `/sdcard/AntiGem/orch`; panoul nu inventează stări și nu ascunde un refuz.

## 1. Ce este orchestratorul

Orchestratorul împarte o lucrare în **sarcini**. O sarcină are un obiectiv, un scope (prefixe de
fișiere), un buget în minute, un model și un deliverable: un diff pe un worktree propriu plus un
raport scris. Stările sunt `queued → running → review → merged` sau `failed`.

Regula care ține agenții separați: **două sarcini nu au voie să împartă același scope**. CLI-ul
refuză o revendicare care încalcă regula; nu este o convenție, este o poartă.

## 2. Unde rulează fiecare lucru

Sunt trei medii, iar confuzia dintre ele este cea mai frecventă greșeală:

| mediu | ce poți face | ce nu poți face |
| --- | --- | --- |
| **Termux** | editezi `~/.config/opencode/opencode.json`, rulezi `orch-roster` (publicare), `orch-sync`, `orch-runner` cu lane-uri CLI | nu vede configul containerului |
| **Containerul aplicației** (`com.antigem`) | citește/scrie tabloul din `/sdcard`, aplică rosterul în configul containerului, verifică paritatea, rulează agenții din aplicație | nu poate scrie configul privat din Termux |
| **Aplicația** | panoul, formularele, confirmările, chatul agenților | nu ține un proces în fundal după ce îl închizi |

Tabloul este unul singur: `/sdcard/AntiGem/orch/workspace`. Și Termux, și containerul îl citesc
din același loc.

## 3. Roster și modele

Rosterul este o copie **fără secrete** a agenților din configul OpenCode: nume, model, mod,
descriere, prompt și hash-ul promptului. Cheile API nu pleacă niciodată pe `/sdcard`.

Fluxul complet:

1. În Termux, după ce schimbi un model în `~/.config/opencode/opencode.json`:
   ```sh
   python3 ~/dev/orchestrator/orch-roster
   ```
2. În container (sau din panoul acestei aplicații, butonul **Aplică în container**):
   ```sh
   python3 /sdcard/AntiGem/orch/orch-roster --apply /root/.antigem_bridge/opencode/opencode.json
   python3 /sdcard/AntiGem/orch/orch-roster --verify-agents /root/.antigem_bridge/opencode/opencode.json
   ```
3. Când vrei doar să verifici, fără să modifici nimic:
   ```sh
   python3 /sdcard/AntiGem/orch/orch-roster --verify-agents /root/.antigem_bridge/opencode/opencode.json
   ```

În panou poți schimba modelul unui agent și aplica imediat în container. Modificarea este
păstrată într-un fișier de override pe `/sdcard` (`roster/models.local.json`), ca următoarea
publicare din Termux să o respecte. Sursa de adevăr rămâne configul din Termux; override-ul este
vizibil și poate fi șters.

## 4. Fluxul unei sarcini

```sh
# creează sarcina
python3 /sdcard/AntiGem/orch/orch new \
  --goal "ce trebuie făcut" \
  --owner specialist:code \
  --scope "app/src/main/java/com/example/gemini/ui/orch" \
  --budget 30 \
  --model opencode-go/deepseek-v4.1-flash

# revendică: creează worktree-ul și branch-ul
python3 /sdcard/AntiGem/orch/orch claim <id>

# agentul lucrează în worktree, scrie raportul și face commit
# apoi predai raportul
python3 /sdcard/AntiGem/orch/orch finish <id> --report /sdcard/AntiGem/orch/workspace/reports/<id>.md

# înregistrezi run-ul CI și concluzia
python3 /sdcard/AntiGem/orch/orch ci <id> --run <run-id> --conclusion success

# verdictul: PASS cere un CI verde înregistrat
python3 /sdcard/AntiGem/orch/orch verdict <id> --verdict PASS --reason "review ok"
python3 /sdcard/AntiGem/orch/orch merge <id>
python3 /sdcard/AntiGem/orch/orch archive <id>
```

`finish` refuză dacă raportul lipsește, worktree-ul lipsește sau nu există diff față de master.
`verdict PASS` refuză fără `ciRunId` și fără concluzia `success`. `merge` face fast-forward și
împinge; folosește `--check` întâi și `--no-push` dacă vrei să verifici local.

## 5. Fan-out și harvest

Fan-out-ul pornește mai mulți candidați pe aceeași sarcină, fiecare cu worktree-ul lui:

```sh
python3 /sdcard/AntiGem/orch/orch fanout <id> --agents beam,flash,mercury --budget 15
python3 /sdcard/AntiGem/orch/orch hunks <id>
python3 /sdcard/AntiGem/orch/orch harvest <id> --agents beam,flash
python3 /sdcard/AntiGem/orch/orch harvest <id> --plan /sdcard/AntiGem/orch/workspace/plans/<id>.json
```

`hunks` este citire; `harvest` aplică diff-urile alese. `--drop agent=motiv` consemnează un
candidat respins, ca să nu fie confundat cu unul care lipsește. Planul scris este pentru selecția
manuală de hunk-uri; CLI-ul nu ghicește jumătăți de diff.

## 6. Runner

Runner-ul duce sarcinile `queued` până în `review`, fără să apeleze `verdict` sau `merge`:

```sh
ORCH=/sdcard/AntiGem/orch/orch \
ORCH_LANE_CMD='free-pi run' \
python3 /sdcard/AntiGem/orch/orch-runner --dry-run
```

Scoate `--dry-run` doar după ce ai citit ce urmează să pornească. Runner-ul are buget și idle
timeout, iar la sfârșit apelează `finish`. Nu rămâne nimic în fundal după ce comanda se termină.

## 7. Agenții din aplicație

AGY, Claude, OpenCode, Hermes și DSH pot primi o sarcină din panou. Panoul deschide un chat nou
cu agentul ales, îi trimite promptul de lane (task, scope, worktree, raport) și așteaptă să se
termine turul. Apoi îți arată răspunsul, salvează raportul și **tu** apeși `finish`, după ce ai
văzut diff-ul.

Ce rămâne manual, cinstit:

- aprobările de permisiuni și autentificarea rămân în chatul agentului;
- Hermes nu primește un director de lucru pe conversație; rulează în workspace-ul lui;
- AGY schimbă proiectul activ când îi ceri un worktree, deci chatul lui vede proiectul respectiv;
- niciun agent din aplicație nu este „headless” în sensul runner-ului CLI: rulează un tur de chat,
  nu un proces separat.

Pentru automatizare completă folosește runner-ul cu lane-urile CLI din roster. Agenții din
aplicație sunt pentru lucrul supravegheat, cu diff-ul și raportul la vedere.

## 8. Depanare

| simptom | cauză probabilă | ce faci |
| --- | --- | --- |
| `Orchestratorul nu e accesibil` | lipsește `python3` sau `/sdcard/AntiGem/orch/orch` | verifică `python3 --version` și calea publicată |
| `exit 124` | comanda a depășit timpul | rulează din nou cu un timeout mai mare sau verifică procesul |
| `exit 127` | comanda nu există în acel mediu | folosește mediul corect (Termux vs container) |
| `exit 3` la `finish` | raport gol, worktree lipsă sau fără diff | verifică worktree-ul și scrie raportul |
| `exit 4` la `verdict PASS` | nu există CI verde înregistrat | rulează `ci --run ... --conclusion success` |
| `exit 6` | CI roșu | citește logul, repară, `retry` |
| digest diferit | rosterul publicat nu corespunde configului | rulează `orch-roster` în Termux, apoi aplică |
| repo lipsă în container | containerul nu are checkout | folosește **Pregătește repository-ul** în panou |

## 9. Siguranță

- Nu scrie niciodată chei API în fișiere de pe `/sdcard`.
- `merge`, `harvest --drop`, `fanout` peste mai mulți agenți și runner-ul real cer confirmare
  tastată; `auto-merge` este oprit implicit.
- Panoul afișează codul de ieșire și textul comenzii; un refuz este un rezultat, nu o eroare de
  ascuns.
- Nu lăsa procese în fundal: runner-ul rulează în prim-plan, cu timeout, și se oprește la final.

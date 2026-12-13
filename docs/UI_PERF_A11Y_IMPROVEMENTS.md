# UI mai rapidă, mai elegantă de folosit și mai accesibilă — AntiGem

Branch: `feat/ui-perf-a11y` · bază: `master` (`ceb858d`) · PR pentru verificare CI
(`.github/workflows/build-standard.yml` rulează pe branchuri `feat/**`).

> Ce face PR-ul ăsta, pe scurt: repară 3 lucruri concrete, verificate în cod, care fac
> aplicația să se miște greu și să fie greu de folosit — un cache fără limită în chat,
> butoane mai mici decât minimul Material și un ecran întreg (Pets) unde ajutoarele de
> accesibilitate erau dezactivate din cod. Nu este un redesign complet al UI-ului și nu
> atinge niciunul dintre cele 56 de buguri din auditul DSH / nucleu
> (`antigem-dsh-audit-bugs.md`): acelea rămân de reparat separat, cu prioritate pe cele 4
> de securitate mare (daemon fără auth, Zip Slip la restore, SSH fără verificare host,
> APK fără hash).

## 1. Ce s-a verificat în repo

- `app/src/main/java/com/example/gemini/ui/chat/ChatFeedCache.kt` — cache-ul de feed al chatului
- `app/src/main/java/com/example/gemini/ui/components/ChatWebViewCache.kt` — WebView-urile ținute în chat
- `app/src/main/java/com/example/gemini/ui/components/CodeBlock.kt` (`CodeBlockCache`),
  `MarkdownContent.kt` (`MarkdownTextCache`), `VideoThumbnailCache.kt` — celelalte cache-uri de UI
- `app/src/main/java/com/example/gemini/ui/components/A11y.kt`,
  `app/src/main/java/com/example/gemini/ui/dsh/DshLocalUi.kt` — țintele de atingere / TalkBack
- `app/src/main/java/com/example/gemini/ui/components/FloatingSwitcherWidget.kt`,
  `PageOverview.kt`, `app/src/main/java/com/example/gemini/ui/dsh/DshProvidersPage.kt`,
  `app/src/main/java/com/example/gemini/ui/settings/PetsSettingsScreen.kt` — ecranele care le folosesc
- Analiza CPU/RAM anterioară (`antigem-cpu-ram-analiza.md`): pets **nu** sunt problema;
  2,5 GB vin din cele 5 procese calde ale agenților, WebView-uri și cache-uri fără limită.

## 2. Buguri găsite și reparate în PR

### 2.1 Chatul crește fără limită în RAM — mare (performanță)

**Fișier:** `ui/chat/ChatFeedCache.kt:35` (înainte)

```kotlin
val cache = ConcurrentHashMap<String, List<ChatFeedItem>>()
```

Fără nicio limită, fără eviction, golit doar la `clear()`. Cheia conține `content.hashCode()`,
deci un reply în streaming creează o cheie nouă la fiecare chunk. Într-un chat lung cache-ul
crește toată viața procesului: mai mult RAM ținut, scroll mai lent, GC mai des.

**Fix:** același API public (`cache`, `getOrParse()`, `prewarm()`, `clear()`), dar în spate un
`LinkedHashMap` cu ordine de acces, limitat la **128 de intrări** (`MAX_CACHED_FEEDS`), învelit
în `Collections.synchronizedMap`. Cea mai veche versiune de mesaj parsată e eliminată prima.
O cursă la citire/scriere doar re-parsează un mesaj, nu strică feed-ul.

**Ce s-a verificat că era deja bine:** `CodeBlockCache` e deja `LruCache(400)`,
`MarkdownTextCache` e `LruCache(600)`, `VideoThumbnailCache` e `LruCache(12 MB)` —
nu le-am atins. `ChatWebViewCache` limitează deja WebView-urile parcate la 12 (`MAX_PARKED`).

### 2.2 Înălțimile WebView-urilor nu se ștergeau odată cu view-ul — mic

**Fișier:** `ui/components/ChatWebViewCache.kt` (`dropParked()`, `dropDead()`)

Când un WebView parcat era distrus (memorie puțină / renderer mort), intrarea din `entries`
dispărea, dar `heights[slot]` rămânea. **Fix:** `heights.remove(slot)` în ambele locuri
(`close()` îl golea deja). Notă onestă: `setHeight()` nu e apelat nicăieri azi, deci harta e
goală în practică — fixul e preventiv, nu o scurgere activă măsurată.

### 2.3 Ținta minimă de atingere era 48dp doar cu TalkBack pornit — mediu (accesibilitate)

**Fișiere:** `ui/components/A11y.kt:79`, `ui/dsh/DshLocalUi.kt:77` (înainte)

```kotlin
fun Modifier.a11yMinTouchTarget(talkBackOn: Boolean, minSize: Dp = 48.dp): Modifier =
    if (talkBackOn) this.sizeIn(minWidth = minSize, minHeight = minSize) else this
```

48dp e minimul Material **pentru toată lumea**, nu doar pentru TalkBack. Cu poarta asta, orice
utilizator fără TalkBack primea țintele mici.

**Fix:** `a11yMinTouchTarget()` aplică mereu `sizeIn(48dp, 48dp)`. Parametrul `talkBackOn`
rămâne (cu default `true`) ca să nu se spargă apelurile existente; nu mai condiționează nimic.
Efect vizibil: butoanele mici devin mai ușor de atins, fără să-și schimbe aspectul vizual
(iconița rămâne 16–20dp, doar zona de atingere crește la 48dp).

### 2.4 Ordinea modificatorilor anula ținta minimă — mediu (accesibilitate)

În Compose, un `.size(32.dp)` **după** `.a11yMinTouchTarget()` suprascrie minimul de 48dp.
Asta se întâmpla în 5 locuri:

| Fișier | Loc | Înainte | După |
|---|---|---|---|
| `ui/dsh/DshProvidersPage.kt:1214,1217` | butoanele edit / șterge model | `a11y… .size(32.dp)` → 32dp reali | `.size(32.dp)` șters; `IconButton` rămâne la 48dp default |
| `ui/components/FloatingSwitcherWidget.kt:351,381` | butoanele collapse / lock | `a11y… .size(32.dp)` | `.size(32.dp)` mutat **înainte** de `a11y…` |
| `ui/components/PageOverview.kt:451` | selectorul de layout | `a11y… .size(34.dp)` | `.size(34.dp)` mutat **înainte** de `a11y…` |

Regula, scrisă acum și în comentariul funcției: **`a11yMinTouchTarget()` se pune ULTIMUL în lanț.**

### 2.5 Ecranul Pets avea accesibilitatea dezactivată din cod — mare (accesibilitate)

**Fișier:** `ui/settings/PetsSettingsScreen.kt:111-114` (înainte)

```kotlin
private val LocalTalkBackOn = staticCompositionLocalOf { false }   // niciodată furnizat → mereu false
private fun Modifier.a11yMinTouchTarget(enabled: Boolean): Modifier = this   // no-op
private fun Modifier.mergedIntoRow(): Modifier = this                         // no-op
private fun Modifier.toggleRowSemantics(checked: Boolean, onCheckedChange: (Boolean) -> Unit): Modifier = this  // no-op
```

Fișierul își definea propriile stub-uri private care umbreau implementările reale din
`ui/components/A11y.kt`. Consecințe reale: TalkBack citea rândul cu pet ca două opriri
(rând + switch, în loc de un singur switch), iar butoanele de editare (36dp) și de
„Folosește” (32dp înălțime) rămâneau sub minim.

**Fix:** stub-urile șterse; fișierul importă acum `a11yMinTouchTarget`, `mergedIntoRow`,
`toggleRowSemantics` din `ui.components`. Apelurile au fost reordonate ca la 2.4
(`.size(36.dp)` / `.height(32.dp)` eliminate, `a11yMinTouchTarget()` ultimul), deci
butoanele de editare ajung la 48dp și butonul „Folosește” la 48dp înălțime.
Aspectul vizual se schimbă ușor (butonul „Folosește” e cu ~8dp mai înalt) — e prețul corect
pentru ținta minimă.

## 3. Ce NU face PR-ul ăsta (deliberat)

- **Nu redesenează UI-ul.** Un GUI „mai elegant” complet (temă unitară, ierarhie, spațiere,
  navigație simplificată) e o muncă de design + mai multe PR-uri, nu o schimbare sigură
  într-unul singur. Ce face PR-ul: face țintele de atingere și comportamentul TalkBack
  corecte peste tot unde erau stricate — baza pe care se poate construi redesignul.
- **Nu oprește agenții / nu pune idle-stop** (cea mai mare sursă a celor 2,5 GB, din analiza
  CPU/RAM). Asta schimbă comportamentul la runtime și trebuie testat pe telefon, separat.
- **Nu repară cele 56 de buguri din audit** și mai ales nu atinge cele 4 de securitate mare.
  Lista rămâne în `antigem-dsh-audit-bugs.md`.
- **Nu schimbă CI.** Workflow-ul `build-standard.yml` rulează la testare doar
  `com.example.gemini.data.agent.dsh.*` și `com.example.gemini.data.privatespace.*`.
  Testul nou de mai jos **nu** e executat de CI azi — e verificat local cu
  `./gradlew :app:testStandardDebugUnitTest --tests "com.example.gemini.ui.chat.ChatFeedCacheTest"`.
  Dacă vrei, următorul pas e extinderea filtrului de teste din workflow (cu grijă la timeout-ul
  de 55 de minute).

## 4. Test nou

`app/src/test/java/com/example/gemini/ui/chat/ChatFeedCacheTest.kt`:

- același mesaj parsat de două ori → același obiect din cache (cache hit);
- 178 de mesaje distincte → `cache.size <= 128`, cel mai recent mesaj supraviețuiește,
  cele mai vechi sunt eliminate;
- `clear()` golește cache-ul.

## 5. Cum verifici

**CI (automat, la PR):** build APK standard semnat + testele DSH / private-space.
Verifică în PR ca jobul `build-standard` să fie verde; un eșec acolo înseamnă că PR-ul
nu se poate mergea.

**Local (rapid):**

```bash
./gradlew :app:testStandardDebugUnitTest --tests "com.example.gemini.ui.chat.ChatFeedCacheTest"
```

**Pe telefon (manual, 5 minute):**

1. Deschide un chat lung, derulează mult, trimite câteva reply-uri lungi — scroll-ul trebuie
   să rămână fluid; aplicația nu trebuie să crească vizibil în RAM față de înainte.
2. Pornește TalkBack: rândul cu pet din Settings → Pets se citește ca un singur switch;
   butoanele edit/șterge de la modelele DSH și butonul „Folosește” de la pets se ating ușor.
3. Fără TalkBack: aceleași butoane au zona de atingere de 48dp (se simte la atingere, aspectul
   iconițelor nu s-a schimbat).

**Ce NU s-a măsurat:** nu am rulat aplicația și nu am măsurat MB înainte/după — cifrele de
RAM/CPU din analiza anterioară sunt structurale, din cod. Orice cifră de tipul „cu X MB mai
puțin” ar fi inventată fără o măsurare pe telefon; verificarea de mai sus e cea care contează.

## 6. Pași următori propuși (nu în PR)

1. Idle-stop pentru agenți + limită de taburi WebView (cele mai mari câștiguri de RAM/CPU).
2. Repararea celor 4 buguri de securitate mare din audit, înainte de orice altceva.
3. Redesign UI pe baza fundației de accesibilitate de aici (temă, densitate, navigație).
4. Extinderea testelor CI și la `ui.chat.*`.

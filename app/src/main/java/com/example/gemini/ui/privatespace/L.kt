package com.example.gemini.ui.privatespace

import java.util.Locale

/**
 * Strings for the Private Space UI. English texts are copied verbatim from en.json; the Romanian ones are
 * translated here so the page has no dependency on the app-wide language tables or generated code.
 */
object L {
    private val ro: Boolean get() = Locale.getDefault().language == "ro"

    /** Replaces every {name} in [text] with its value; unknown names are left alone. */
    private fun fill(text: String, vararg pairs: Pair<String, Any?>): String {
        var out = text
        pairs.forEach { (name, value) -> out = out.replace("{$name}", value.toString()) }
        return out
    }

    /** Romanian uses the singular for 1 and the plural for every other count. */
    private fun plural(count: Int, one: String, other: String): String =
        fill(if (count == 1) one else other, "count" to count)

    object common {
        val add: String get() = if (ro) "Adaugă" else "Add"
        val back: String get() = if (ro) "Înapoi" else "Back"
        val cancel: String get() = if (ro) "Anulează" else "Cancel"
        val clear: String get() = if (ro) "Șterge" else "Clear"
        val collapse: String get() = if (ro) "Restrânge" else "Collapse"
        val continueText: String get() = if (ro) "Continuă" else "Continue"
        val copied: String get() = if (ro) "Copiat" else "Copied"
        val copy: String get() = if (ro) "Copiază" else "Copy"
        val dismiss: String get() = if (ro) "Închide" else "Dismiss"
        val done: String get() = if (ro) "Gata" else "Done"
        val edit: String get() = if (ro) "Editează" else "Edit"
        val expand: String get() = if (ro) "Extinde" else "Expand"
        val justNow: String get() = if (ro) "chiar acum" else "just now"
        val more: String get() = if (ro) "Mai multe" else "More"
        val ok: String get() = if (ro) "OK" else "OK"
        val open: String get() = if (ro) "Deschide" else "Open"
        val save: String get() = if (ro) "Salvează" else "Save"
        val search: String get() = if (ro) "Caută" else "Search"
        val settings: String get() = if (ro) "Setări" else "Settings"
        val untitled: String get() = if (ro) "Fără titlu" else "Untitled"
    }

    object privateSpace {
        object backup {
            val chooseWhere: String get() = if (ro) "Alege unde se salvează" else "Choose where to save"
            val createText: String get() = if (ro) "Fișierul backup este criptat. Se deschide doar cu parola ta principală sau cheia de recuperare, pe orice telefon. Niciodată cu PIN-ul sau amprenta. Introdu parola principală pentru a continua." else "The backup file is encrypted. It opens only with your master password or recovery key, on any phone. Never with the PIN or fingerprint. Enter your master password to continue."
            val createTitle: String get() = if (ro) "Creează un backup" else "Create a backup"
            val fromOtherSpace: String get() = if (ro) "A fost făcut din alt Spațiu Privat (alt telefon sau unul mai vechi)." else "It was made from another Private Space (another phone or an older one)."
            val fromThisSpace: String get() = if (ro) "A fost făcut din acest Spațiu Privat." else "It was made from this Private Space."
            val itsMasterPassword: String get() = if (ro) "Parola principală a backupului" else "The backup's master password"
            val merge: String get() = if (ro) "Îmbină în spațiul meu" else "Merge into my space"
            val mergeHint: String get() = if (ro) "Adaugă ce e nou. Când un element există în ambele, câștigă modificarea mai recentă. Nu se pierde nimic." else "Adds what is new. When an item is in both, the newer change wins. Nothing is lost."
            fun mergeResult(added: Any, updated: Any, unchanged: Any): String = fill(if (ro) "Îmbinat: {added} adăugate, {updated} actualizate, {unchanged} deja la zi." else "Merged: {added} added, {updated} updated, {unchanged} already up to date.", "added" to added, "updated" to updated, "unchanged" to unchanged)
            val notABackupText: String get() = if (ro) "Acest fișier nu este un backup de Spațiu Privat sau este deteriorat." else "This file isn't a Private Space backup, or it is damaged."
            val notABackupTitle: String get() = if (ro) "Nu e un backup de Spațiu Privat" else "Not a Private Space backup"
            fun openText(date: Any): String = fill(if (ro) "Backup făcut {date}. Introdu parola principală pe care o avea spațiul atunci sau cheia lui de recuperare." else "Backup made {date}. Enter the master password its space had then, or its recovery key.", "date" to date)
            val openTitle: String get() = if (ro) "Deschide backupul" else "Open backup"
            fun openedCount(count: Int): String = plural(
                count,
                if (ro) "Acest backup are {count} element." else "This backup has {count} item.",
                if (ro) "Acest backup are {count} elemente." else "This backup has {count} items."
            )
            val openedTitle: String get() = if (ro) "Backup deschis" else "Backup opened"
            val replace: String get() = if (ro) "Înlocuiește tot" else "Replace everything"
            val replaceConfirmText: String get() = if (ro) "Tot ce este acum în Spațiul tău Privat este înlocuit cu elementele din backup. Elementele care există doar aici se șterg." else "Everything now in your Private Space is replaced by the backup's items. Items that are only here are deleted."
            val replaceConfirmTitle: String get() = if (ro) "Înlocuiește tot?" else "Replace everything?"
            val replaceHint: String get() = if (ro) "Elementele tale devin exact cele din backup. Parola ta principală și cheia de recuperare rămân la fel." else "Your items become exactly the backup's. Your master password and recovery key stay the same."
            val replaceWord: String get() = if (ro) "ÎNLOCUIEȘTE" else "REPLACE"
            val replaced: String get() = if (ro) "Înlocuit cu backupul." else "Replaced with the backup."
            val restored: String get() = if (ro) "Spațiul Privat a fost restaurat." else "Private Space restored."
            val saveFailed: String get() = if (ro) "Backupul nu a putut fi salvat." else "Couldn't save the backup."
            val saved: String get() = if (ro) "Backup salvat." else "Backup saved."
            val usePasswordInstead: String get() = if (ro) "Folosește-i parola principală" else "Use its master password instead"
            val useRecoveryInstead: String get() = if (ro) "Folosește-i cheia de recuperare" else "Use its recovery key instead"
            val wrongPassword: String get() = if (ro) "Parolă greșită pentru acest backup." else "Wrong password for this backup."
        }

        object common {
            fun copiedClears(count: Int): String = plural(
                count,
                if (ro) "Copiat. Se șterge din clipboard după {count} secundă." else "Copied. It is cleared from the clipboard in {count} second.",
                if (ro) "Copiat. Se șterge din clipboard după {count} secunde." else "Copied. It is cleared from the clipboard in {count} seconds."
            )
            fun copiedClearsKeyboard(count: Int): String = plural(
                count,
                if (ro) "Copiat. Se șterge din clipboard după {count} secundă. Pe această versiune de Android tastatura poate păstra valoarea în istoricul ei." else "Copied. It is cleared from the clipboard in {count} second. Your keyboard may still keep it in its clipboard history on this Android version.",
                if (ro) "Copiat. Se șterge din clipboard după {count} secunde. Pe această versiune de Android tastatura poate păstra valoarea în istoricul ei." else "Copied. It is cleared from the clipboard in {count} seconds. Your keyboard may still keep it in its clipboard history on this Android version."
            )
            fun copiedClearsOldAndroid(count: Int): String = plural(
                count,
                if (ro) "Copiat. Se șterge din clipboard după {count} secundă. Pe această versiune de Android alte aplicații pot citi clipboardul între timp." else "Copied. It is cleared from the clipboard in {count} second. On this Android version other apps can read the clipboard meanwhile.",
                if (ro) "Copiat. Se șterge din clipboard după {count} secunde. Pe această versiune de Android alte aplicații pot citi clipboardul între timp." else "Copied. It is cleared from the clipboard in {count} seconds. On this Android version other apps can read the clipboard meanwhile."
            )
            fun copyField(name: Any): String = fill(if (ro) "Copiază {name}" else "Copy {name}", "name" to name)
            val hiddenValue: String get() = if (ro) "Valoare ascunsă" else "Hidden value"
            val hideValue: String get() = if (ro) "Ascunde" else "Hide"
            val showValue: String get() = if (ro) "Arată" else "Show"
            fun typeToConfirm(word: Any): String = fill(if (ro) "Scrie {word} pentru a confirma" else "Type {word} to confirm", "word" to word)
        }

        object field {
            val cardNumber: String get() = if (ro) "Număr card" else "Card number"
            val cardPin: String get() = if (ro) "PIN card" else "Card PIN"
            val cardholder: String get() = if (ro) "Nume pe card" else "Name on card"
            val cvv: String get() = if (ro) "Cod de securitate (CVV)" else "Security code (CVV)"
            val database: String get() = if (ro) "Bază de date" else "Database"
            val envVar: String get() = if (ro) "Variabilă de mediu" else "Environment variable"
            val expires: String get() = if (ro) "Expiră" else "Expires"
            val expiry: String get() = if (ro) "Data expirării" else "Expiry date"
            val host: String get() = if (ro) "Gazdă" else "Host"
            val key: String get() = if (ro) "Cheie" else "Key"
            val network: String get() = if (ro) "Nume rețea" else "Network name"
            val passphrase: String get() = if (ro) "Frază de acces" else "Passphrase"
            val password: String get() = if (ro) "Parolă" else "Password"
            val port: String get() = if (ro) "Port" else "Port"
            val privateKey: String get() = if (ro) "Cheie privată" else "Private key"
            val publicKey: String get() = if (ro) "Cheie publică" else "Public key"
            val security: String get() = if (ro) "Tip securitate" else "Security type"
            val service: String get() = if (ro) "Serviciu" else "Service"
            val totp: String get() = if (ro) "Secret 2FA" else "2FA secret"
            val unnamed: String get() = if (ro) "Câmp" else "Field"
            val username: String get() = if (ro) "Utilizator sau e-mail" else "Username or email"
            val website: String get() = if (ro) "Site sau aplicație" else "Website or app"
        }

        object gen {
            val again: String get() = if (ro) "Parolă nouă" else "New password"
            val avoidSimilar: String get() = if (ro) "Evită caractere asemănătoare (l, 1, O, 0)" else "Avoid look-alikes (l, 1, O, 0)"
            val digits: String get() = if (ro) "Cifre (0-9)" else "Numbers (0-9)"
            fun length(count: Any): String = fill(if (ro) "Lungime: {count}" else "Length: {count}", "count" to count)
            val lower: String get() = if (ro) "Litere mici (a-z)" else "Small letters (a-z)"
            val symbols: String get() = if (ro) "Simboluri (!@#…)" else "Symbols (!@#…)"
            val title: String get() = if (ro) "Generator de parole" else "Password generator"
            val upper: String get() = if (ro) "Litere mari (A-Z)" else "Capital letters (A-Z)"
            val use: String get() = if (ro) "Folosește-o" else "Use it"
        }

        object item {
            val addField: String get() = if (ro) "Adaugă câmp" else "Add field"
            fun created(date: Any): String = fill(if (ro) "Creat {date}" else "Created {date}", "date" to date)
            val deleteForever: String get() = if (ro) "Șterge definitiv" else "Delete forever"
            val deleteForeverText: String get() = if (ro) "Acest element se șterge definitiv. Backupurile făcute mai devreme îl conțin încă." else "This item is deleted for good. Backups you made earlier still have it."
            val deleteForeverTitle: String get() = if (ro) "Șterge definitiv?" else "Delete forever?"
            val discard: String get() = if (ro) "Renunță" else "Discard"
            val discardText: String get() = if (ro) "Modificările tale la acest element nu sunt salvate încă." else "Your changes to this item are not saved yet."
            val discardTitle: String get() = if (ro) "Renunți la modificări?" else "Discard changes?"
            val editTitle: String get() = if (ro) "Editează" else "Edit"
            val fieldName: String get() = if (ro) "Nume câmp" else "Field name"
            fun history(count: Int): String = plural(
                count,
                if (ro) "Valoare veche ({count})" else "Old value ({count})",
                if (ro) "Valori vechi ({count})" else "Old values ({count})"
            )
            fun historyEntry(field: Any, date: Any): String = fill(if (ro) "{field} · folosită până la {date}" else "{field} · used until {date}", "field" to field, "date" to date)
            val inTrashNote: String get() = if (ro) "Acest element este în coșul de gunoi." else "This item is in the trash."
            val keepEditing: String get() = if (ro) "Continuă editarea" else "Keep editing"
            val makeFavorite: String get() = if (ro) "Adaugă la favorite" else "Add to favorites"
            val moveToTrash: String get() = if (ro) "Mută în coșul de gunoi" else "Move to trash"
            val movedToTrash: String get() = if (ro) "Mutat în coșul de gunoi" else "Moved to the trash"
            fun newTitle(type: Any): String = fill(if (ro) "Nou {type}" else "New {type}", "type" to type)
            val notes: String get() = if (ro) "Note" else "Notes"
            fun removeField(name: Any): String = fill(if (ro) "Elimină {name}" else "Remove {name}", "name" to name)
            val restore: String get() = if (ro) "Restaurează" else "Restore"
            val restored: String get() = if (ro) "Restaurat" else "Restored"
            val tags: String get() = if (ro) "Etichete" else "Tags"
            val tagsHint: String get() = if (ro) "muncă, github, server" else "work, github, server"
            val title: String get() = if (ro) "Titlu" else "Title"
            val totpHint: String get() = if (ro) "Lipește cheia de configurare sau linkul otpauth:// din configurarea 2FA a site-ului" else "Paste the setup key or the otpauth:// link from the site's 2FA setup"
            val totpInvalid: String get() = if (ro) "Aceasta nu este o cheie 2FA validă." else "This isn't a valid 2FA setup key."
            val unfavorite: String get() = if (ro) "Elimină din favorite" else "Remove from favorites"
            fun updated(date: Any): String = fill(if (ro) "Modificat {date}" else "Changed {date}", "date" to date)
        }

        object kind {
            val multiline: String get() = if (ro) "Text lung" else "Long text"
            val secret: String get() = if (ro) "Ascuns (parolă, cheie)" else "Hidden (password, key)"
            val secretMultiline: String get() = if (ro) "Text lung ascuns" else "Hidden long text"
            val text: String get() = if (ro) "Text" else "Text"
            val totp: String get() = if (ro) "Cod 2FA" else "2FA code"
            val url: String get() = if (ro) "Legătură" else "Link"
        }

        object list {
            val add: String get() = if (ro) "Adaugă" else "Add"
            val all: String get() = if (ro) "Toate" else "All"
            fun deletedAgo(time: Any): String = fill(if (ro) "Șters {time}" else "Deleted {time}", "time" to time)
            val empty: String get() = if (ro) "Încă nimic aici" else "Nothing here yet"
            val emptyHint: String get() = if (ro) "Apasă + pentru a adăuga un login, cheie API, cod 2FA, cheie SSH sau notă." else "Tap + to add a login, API key, 2FA code, SSH key or note."
            val emptyTrash: String get() = if (ro) "Golește coșul" else "Empty trash"
            val emptyTrashText: String get() = if (ro) "Tot ce este în coș se șterge definitiv." else "Everything in the trash is deleted for good."
            val emptyTrashTitle: String get() = if (ro) "Golești coșul?" else "Empty the trash?"
            val everything: String get() = if (ro) "Totul" else "Everything"
            val favorite: String get() = if (ro) "Favorit" else "Favorite"
            val favorites: String get() = if (ro) "Favorite" else "Favorites"
            val lockNow: String get() = if (ro) "Blochează acum" else "Lock now"
            fun noMatches(query: Any): String = fill(if (ro) "Nimic nu corespunde „{query}”" else "Nothing matches “{query}”", "query" to query)
            val search: String get() = if (ro) "Caută în Spațiul Privat" else "Search Private Space"
            val sortName: String get() = if (ro) "Sortează după nume" else "Sort by name"
            val sortRecent: String get() = if (ro) "Sortează după ultima modificare" else "Sort by last change"
            val trash: String get() = if (ro) "Coș" else "Trash"
            val trashEmpty: String get() = if (ro) "Coșul este gol" else "The trash is empty"
            val trashInfo: String get() = if (ro) "Elementele rămân în coș 30 de zile." else "Items stay in the trash for 30 days."
        }

        object lock {
            val deleteDigit: String get() = if (ro) "Șterge cifra" else "Delete digit"
            val enterPassword: String get() = if (ro) "Introdu parola principală" else "Enter your master password"
            val enterPin: String get() = if (ro) "Introdu PIN-ul" else "Enter your PIN"
            val enterRecovery: String get() = if (ro) "Introdu cheia de recuperare" else "Enter your recovery key"
            val eraseConfirm: String get() = if (ro) "Șterge tot" else "Delete everything"
            val eraseText: String get() = if (ro) "Tot ce este în Spațiul tău Privat se șterge definitiv. Fă asta doar dacă ai pierdut atât parola principală, cât și cheia de recuperare. Backupurile salvate nu sunt afectate." else "Everything in your Private Space is deleted for good. Do this only if you lost both your master password and your recovery key. Backups you saved are not touched."
            val eraseTitle: String get() = if (ro) "Ștergi Spațiul Privat?" else "Delete Private Space?"
            val eraseWord: String get() = if (ro) "ȘTERGE" else "DELETE"
            val fingerprintFailed: String get() = if (ro) "Deblocarea cu amprenta a eșuat. Folosește PIN-ul sau parola principală." else "Fingerprint unlock failed. Use your PIN or master password."
            val fingerprintTitle: String get() = if (ro) "Deblochează Spațiul Privat" else "Unlock Private Space"
            val forgotPassword: String get() = if (ro) "Ai uitat parola principală? Folosește cheia de recuperare" else "Forgot the master password? Use the recovery key"
            val locked: String get() = if (ro) "Spațiul Privat este blocat" else "Private Space is locked"
            val lostBoth: String get() = if (ro) "Ai pierdut ambele? Șterge și începe din nou" else "Lost both? Delete and start over"
            fun masterDue(count: Int): String = plural(
                count,
                if (ro) "Parola principală se cere în fiecare zi, ca să nu o uiți. Amprenta și PIN-ul funcționează din nou după ce o introduci." else "Your master password is asked every day so you don't forget it. Fingerprint and PIN work again after you enter it.",
                if (ro) "Parola principală se cere la fiecare {count} zile, ca să nu o uiți. Amprenta și PIN-ul funcționează din nou după ce o introduci." else "Your master password is asked every {count} days so you don't forget it. Fingerprint and PIN work again after you enter it."
            )
            val noticeFingerprintChanged: String get() = if (ro) "Amprentelor de pe acest telefon li s-au schimbat, deci deblocarea cu amprenta a fost oprită. Deblochează cu parola principală, apoi activeaz-o din nou în setări." else "Fingerprints on this phone changed, so fingerprint unlock was turned off. Unlock with your master password, then turn it on again in settings."
            fun noticePinLockedOut(count: Int): String = plural(
                count,
                if (ro) "PIN greșit de {count} ori: PIN-ul a fost oprit, iar cheia lui a fost ștearsă din cipul de securitate. Deblochează cu parola principală și setează un PIN nou în setări." else "Wrong PIN {count} time: the PIN was turned off and its key deleted from the security chip. Unlock with your master password and set a new PIN in settings.",
                if (ro) "PIN greșit de {count} ori: PIN-ul a fost oprit, iar cheia lui a fost ștearsă din cipul de securitate. Deblochează cu parola principală și setează un PIN nou în setări." else "Wrong PIN {count} times: the PIN was turned off and its key deleted from the security chip. Unlock with your master password and set a new PIN in settings."
            )
            fun noticePinOutside(count: Int): String = plural(
                count,
                if (ro) "De la ultima deblocare cu PIN, {count} încercare de PIN a fost făcută în afara tastaturii PIN AntiGem. Dacă nu ai fost tu, o aplicație sau un agent AI de pe telefon îți ghicește PIN-ul: schimbă PIN-ul și fă o cheie de recuperare nouă în setări." else "{count} PIN try was made outside AntiGem's PIN pad since your last PIN unlock. If it wasn't you, an app or AI agent on this phone is guessing your PIN: change your PIN and make a new recovery key in settings.",
                if (ro) "De la ultima deblocare cu PIN, {count} încercări de PIN au fost făcute în afara tastaturii PIN AntiGem. Dacă nu ai fost tu, o aplicație sau un agent AI de pe telefon îți ghicește PIN-ul: schimbă PIN-ul și fă o cheie de recuperare nouă în setări." else "{count} PIN tries were made outside AntiGem's PIN pad since your last PIN unlock. If it wasn't you, an app or AI agent on this phone is guessing your PIN: change your PIN and make a new recovery key in settings."
            )
            val noticeTampered: String get() = if (ro) "Deblocarea cu amprentă și PIN a fost oprită: o cheie a Spațiului Privat din cipul de securitate a fost înlocuită în afara AntiGem. Deblochează cu parola principală. Dacă nu tu ai făcut asta, o aplicație sau un agent AI de pe telefon umblă la Spațiul Privat: fă o cheie de recuperare nouă în setări și verifică ce au voie să ruleze agenții tăi." else "Fingerprint and PIN unlock were turned off: a Private Space key in the security chip was replaced outside AntiGem. Unlock with your master password. If you didn't do this, an app or AI agent on this phone is tampering with Private Space: make a new recovery key in settings, and check what your agents are allowed to run."
            fun pinDigitsEntered(count: Int): String = plural(
                count,
                if (ro) "{count} cifră introdusă" else "{count} digit entered",
                if (ro) "{count} cifre introduse" else "{count} digits entered"
            )
            val recoveryKey: String get() = if (ro) "Cheie de recuperare" else "Recovery key"
            fun triesLeft(count: Int): String = plural(
                count,
                if (ro) "{count} încercare rămasă înainte ca PIN-ul să se oprească" else "{count} try left before the PIN turns off",
                if (ro) "{count} încercări rămase înainte ca PIN-ul să se oprească" else "{count} tries left before the PIN turns off"
            )
            val unlock: String get() = if (ro) "Deblochează" else "Unlock"
            val unlocking: String get() = if (ro) "Se deblochează…" else "Unlocking…"
            val useFingerprint: String get() = if (ro) "Folosește amprenta" else "Use fingerprint"
            val usePassword: String get() = if (ro) "Folosește parola principală" else "Use master password"
            val usePin: String get() = if (ro) "Folosește PIN-ul" else "Use PIN"
            val wrongPassword: String get() = if (ro) "Parolă principală greșită." else "Wrong master password."
            fun wrongPin(count: Int): String = plural(
                count,
                if (ro) "PIN greșit. {count} încercare rămasă." else "Wrong PIN. {count} try left.",
                if (ro) "PIN greșit. {count} încercări rămase." else "Wrong PIN. {count} tries left."
            )
            val wrongRecovery: String get() = if (ro) "Această cheie de recuperare nu îl deschide." else "That recovery key doesn't open it."
        }

        object quick {
            val changePin: String get() = if (ro) "Schimbă PIN-ul" else "Change PIN"
            val choosePin: String get() = if (ro) "Alege un PIN" else "Choose a PIN"
            val confirmPin: String get() = if (ro) "Introdu PIN-ul din nou" else "Enter the PIN again"
            val fingerprint: String get() = if (ro) "Amprentă" else "Fingerprint"
            fun fingerprintFailed(error: Any): String = fill(if (ro) "Deblocarea cu amprenta nu a putut fi activată. {error}" else "Couldn't turn fingerprint unlock on. {error}", "error" to error)
            val fingerprintNoHardware: String get() = if (ro) "Acest telefon nu are senzor de amprentă sau față puternic." else "This phone has no strong fingerprint or face sensor."
            val fingerprintNoScreenLock: String get() = if (ro) "Setează mai întâi o blocare a ecranului pe telefon." else "Set a screen lock on the phone first."
            val fingerprintNoneEnrolled: String get() = if (ro) "Adaugă mai întâi o amprentă în setările telefonului." else "Add a fingerprint in the phone's settings first."
            val fingerprintOffHint: String get() = if (ro) "Deblochează cu amprenta. Cheia ei stă în cipul de securitate și funcționează doar după o atingere reală." else "Unlock with your fingerprint. Its key lives in the security chip and works only after a real touch."
            val fingerprintOldAndroid: String get() = if (ro) "Necesită Android 9 sau mai nou." else "Needs Android 9 or newer."
            val fingerprintOn: String get() = if (ro) "Deblocarea cu amprentă este activă." else "Fingerprint unlock is on."
            val fingerprintOnHint: String get() = if (ro) "Activă. O amprentă nouă adăugată pe telefon o oprește, din motive de siguranță." else "On. A new fingerprint added to the phone turns it off for safety."
            val fingerprintPromptSubtitle: String get() = if (ro) "Spațiu Privat" else "Private Space"
            val fingerprintPromptTitle: String get() = if (ro) "Activează deblocarea cu amprentă" else "Turn on fingerprint unlock"
            val pin: String get() = if (ro) "PIN rapid" else "Quick PIN"
            val pinFailed: String get() = if (ro) "PIN-ul nu a putut fi setat pe acest telefon." else "Couldn't set the PIN on this phone."
            val pinMismatch: String get() = if (ro) "PIN-urile nu se potrivesc. Începe din nou." else "The PINs didn't match. Start again."
            fun pinOffHint(count: Int): String = plural(
                count,
                if (ro) "6 sau mai multe cifre pe tastatura proprie AntiGem. După {count} încercare greșită, cipul de securitate își șterge cheia, pentru orice aplicație sau unealtă." else "6 or more digits on AntiGem's own keypad. After {count} wrong try the security chip deletes its key, for any app or tool.",
                if (ro) "6 sau mai multe cifre pe tastatura proprie AntiGem. După {count} încercări greșite, cipul de securitate își șterge cheia, pentru orice aplicație sau unealtă." else "6 or more digits on AntiGem's own keypad. After {count} wrong tries the security chip deletes its key, for any app or tool."
            )
            val pinOldAndroid: String get() = if (ro) "Necesită Android 12 sau mai nou (cipul de securitate trebuie să limiteze încercările)." else "Needs Android 12 or newer (the security chip has to limit the tries)."
            fun pinOnHint(count: Int): String = plural(
                count,
                if (ro) "Activ. Cipul de securitate permite {count} încercare greșită, apoi doar parola principală îl deschide." else "On. The security chip allows {count} wrong try, then only the master password opens it.",
                if (ro) "Activ. Cipul de securitate permite {count} încercări greșite, apoi doar parola principală îl deschide." else "On. The security chip allows {count} wrong tries, then only the master password opens it."
            )
            fun pinRules(min: Any, max: Any): String = fill(if (ro) "{min} până la {max} cifre, fără un tipar ușor precum 123456, 121212, 123321 sau 147258." else "{min} to {max} digits, not an easy pattern like 123456, 121212, 123321 or 147258.", "min" to min, "max" to max)
            val pinSet: String get() = if (ro) "PIN-ul rapid este activ." else "Quick PIN is on."
            val pinTooSimple: String get() = if (ro) "PIN-ul ăsta e prea ușor de ghicit. Alege altul." else "That PIN is too easy to guess. Pick another one."
        }

        object recovery {
            val confirmSaved: String get() = if (ro) "Mi-am salvat cheia de recuperare într-un loc sigur" else "I saved my recovery key somewhere safe"
            val fileName: String get() = if (ro) "AntiGem-Private-Space-Recovery-Key" else "AntiGem-Private-Space-Recovery-Key"
            val fileOnPhone: String get() = if (ro) "Locul ăsta e pe acest telefon, unde agenții AI din terminal pot citi fișierele, deci cheia nu a fost salvată acolo. Alege Google Drive sau alt loc în afara telefonului, ori scrie cheia pe hârtie." else "That place is on this phone, where AI agents in the terminal can read files, so the key was not saved there. Pick Google Drive or another place off the phone, or write the key on paper."
            val fileSaved: String get() = if (ro) "Salvat" else "Saved"
            fun fileText(key: Any, date: Any): String = fill(if (ro) "Cheia de recuperare AntiGem Spațiu Privat\n\n{key}\n\nFăcută la: {date}\n\nAceastă cheie deschide Spațiul tău Privat și backupurile lui dacă uiți parola principală.\nPăstreaz-o într-un loc sigur. Oricine are această cheie și un backup le poate deschide.\n" else "AntiGem Private Space recovery key\n\n{key}\n\nMade: {date}\n\nThis key opens your Private Space and its backups if you forget the master password.\nKeep it somewhere safe. Anyone with this key and a backup can open it.\n", "key" to key, "date" to date)
            val intro: String get() = if (ro) "Dacă uiți parola principală, această cheie deschide Spațiul tău Privat și backupurile lui. Scrie-o pe hârtie sau păstreaz-o într-un loc sigur în afara telefonului (agenții AI din terminal pot citi fișierele telefonului). Se arată doar acum." else "If you forget your master password, this key opens your Private Space and its backups. Write it on paper or keep it somewhere safe off this phone (AI agents in the terminal can read the phone's files). It is shown only now."
            val newPasswordIntro: String get() = if (ro) "Ai deschis Spațiul Privat cu cheia de recuperare. Alege acum o parolă principală nouă. Cheia ta de recuperare continuă să funcționeze." else "You opened your Private Space with the recovery key. Pick a new master password now. Your recovery key keeps working."
            val newPasswordTitle: String get() = if (ro) "Parolă principală nouă" else "New master password"
            val saveFile: String get() = if (ro) "Salvează ca fișier" else "Save as file"
            val title: String get() = if (ro) "Cheia ta de recuperare" else "Your recovery key"
            val warning: String get() = if (ro) "Oricine are această cheie poate deschide Spațiul tău Privat. Păstreaz-o în afara telefonului: agenții AI din terminal pot citi orice fișier de pe stocarea telefonului, iar cu această cheie ar putea deschide spațiul. Nu o lipi într-un chat sau într-o notă. „Salvează ca fișier” acceptă doar locuri în afara telefonului, precum Google Drive. Copierea o pune pe clipboard pentru scurt timp." else "Anyone with this key can open your Private Space. Keep it off this phone: AI agents in the terminal can read every file on the phone's storage, and with this key they could open the space. Don't paste it into a chat or a note. \"Save as file\" only accepts places off the phone, like Google Drive. Copying puts it on the clipboard for a short time."
        }

        object settings {
            val aboutSection: String get() = if (ro) "Securitate" else "Security"
            val autoLock: String get() = if (ro) "Blochează după părăsire" else "Lock after leaving"
            val autoLockHint: String get() = if (ro) "Cât timp după ce părăsești această pagină sau aplicația se blochează. Se blochează și când se stinge ecranul." else "How long after you leave this page or the app it locks. It also locks when the screen turns off."
            val backupSection: String get() = if (ro) "Backupuri" else "Backups"
            val changePassword: String get() = if (ro) "Schimbă parola principală" else "Change master password"
            val changePasswordHint: String get() = if (ro) "Deblocarea rapidă continuă să funcționeze, cu excepția cazului în care înlocuiești și cheile. Backupurile mai vechi păstrează parola lor veche." else "Quick unlock keeps working, unless you also replace the keys. Older backups keep their old password."
            val changePasswordText: String get() = if (ro) "Introdu parola principală actuală, apoi pe cea nouă. Backupurile făcute înainte se deschid în continuare cu parola cu care au fost făcute." else "Enter your current master password, then the new one. Backups you made before still open with the password they were made with."
            val clipboard: String get() = if (ro) "Șterge ce e copiat după" else "Clear copied items after"
            val clipboardHint: String get() = if (ro) "O parolă sau cheie copiată se șterge de pe clipboard după acest timp." else "A copied password or key is wiped from the clipboard after this time."
            val createBackup: String get() = if (ro) "Creează un backup" else "Create a backup"
            val createBackupHint: String get() = if (ro) "Un fișier criptat pe care îl poți păstra oriunde. Se deschide doar cu parola principală sau cheia de recuperare." else "An encrypted file you can keep anywhere. Opens only with the master password or recovery key."
            val currentPassword: String get() = if (ro) "Parola principală actuală" else "Current master password"
            val currentWrong: String get() = if (ro) "Parola principală actuală e greșită." else "The current master password is wrong."
            val dangerSection: String get() = if (ro) "Zonă periculoasă" else "Danger zone"
            fun days(count: Int): String = plural(
                count,
                if (ro) "{count} zi" else "{count} day",
                if (ro) "{count} zile" else "{count} days"
            )
            val deleteConfirm: String get() = if (ro) "Șterge" else "Delete"
            val deleteSpace: String get() = if (ro) "Șterge Spațiul Privat" else "Delete Private Space"
            val deleteSpaceHint: String get() = if (ro) "Șterge tot ce e pe acest telefon. Backupurile salvate nu sunt afectate." else "Deletes everything on this phone. Backups you saved are not touched."
            val deleteText: String get() = if (ro) "Tot ce este în Spațiul tău Privat de pe acest telefon se șterge definitiv, împreună cu cheile de amprentă și PIN. Introdu parola principală pentru a confirma." else "Everything in your Private Space on this phone is deleted for good, with its fingerprint and PIN keys. Enter your master password to confirm."
            val deleteTitle: String get() = if (ro) "Ștergi Spațiul Privat?" else "Delete Private Space?"
            val generatorHint: String get() = if (ro) "Fă o parolă aleatorie puternică și copiaz-o." else "Make a strong random password and copy it."
            fun hours(count: Int): String = plural(
                count,
                if (ro) "{count} oră" else "{count} hour",
                if (ro) "{count} ore" else "{count} hours"
            )
            val howProtected: String get() = if (ro) "Cum este protejat Spațiul Privat" else "How Private Space is protected"
            val howProtectedText: String get() = if (ro) "• Totul este criptat cu AES-256-GCM, folosind o cheie aleatorie a spațiului.\n• Cheia spațiului este încuiată cu parola ta principală prin Argon2id (lent în mod intenționat, ca ghicirea să coste foarte mult) și cu cheia ta de recuperare.\n• Cheile pentru amprentă și PIN stau în cipul de securitate al telefonului și nu îl părăsesc niciodată. Cipul permite doar câteva PIN-uri greșite, pentru orice aplicație sau unealtă, și îi spune lui AntiGem despre încercări făcute în afara tastaturii lui PIN.\n• Spațiul Privat nu are unealtă MCP și nici API în bridge și nu este pus niciodată într-un chat. Agenții AI din terminal văd doar fișiere criptate.\n• Cât timp această pagină e deschisă, capturile de ecran și înregistrarea sunt blocate, pagina e ascunsă de uneltele de control al telefonului și de cititoarele de ecran, cu excepția celor cu adevărat de accesibilitate, iar uneltele de control al telefonului din AntiGem refuză să funcționeze.\n• Secretele copiate sunt ascunse de comanda clipboard din terminal și de miniaplicații și se șterg după timpul stabilit. Tastaturile nu învață ce scrii aici.\n• „Fă o cheie de recuperare nouă” (sau înlocuirea cheilor la schimbarea parolei) înlocuiește și cheia spațiului, ca o copie veche a spațiului să nu poată citi nimic nou.\n• Backupurile se deschid doar cu parola principală sau cheia de recuperare, pe orice telefon.\n• Dacă pierzi atât parola principală, cât și cheia de recuperare, nimeni nu îl poate deschide." else "• Everything is encrypted with AES-256-GCM using a random space key.\n• The space key is locked with your master password through Argon2id (slow on purpose, so guessing is very costly) and with your recovery key.\n• Fingerprint and PIN keys live in the phone's security chip and never leave it. The chip allows only a few wrong PINs, for any app or tool, and tells AntiGem about tries made past its PIN pad.\n• Private Space has no MCP tool and no bridge API, and it is never put in a chat. AI agents in the terminal can only see encrypted files.\n• While this page is open, screenshots and screen recording are blocked, the page is hidden from phone-control tools and screen readers other than real accessibility tools, and AntiGem's phone-control tools refuse to work.\n• Copied secrets are hidden from the terminal's clipboard command and from mini apps, and wiped after the time you set. Keyboards don't learn what you type here.\n• \"Make a new recovery key\" (or replacing the keys when changing the password) also replaces the space key, so an old copy of the space can't read anything new.\n• Backups open only with the master password or recovery key, on any phone.\n• If you lose both the master password and the recovery key, nobody can open it."
            val immediately: String get() = if (ro) "Imediat" else "At once"
            val lockSection: String get() = if (ro) "Blocare" else "Locking"
            val masterEvery: String get() = if (ro) "Cere parola principală la fiecare" else "Ask for the master password every"
            val masterEveryHint: String get() = if (ro) "Amprenta și PIN-ul se opresc până o scrii, ca să nu o uiți." else "Fingerprint and PIN pause until you type it, so you never forget it."
            fun minutes(count: Int): String = plural(
                count,
                if (ro) "{count} min" else "{count} min",
                if (ro) "{count} min" else "{count} min"
            )
            val newPassword: String get() = if (ro) "Parolă principală nouă" else "New master password"
            val newRecovery: String get() = if (ro) "Fă o cheie de recuperare nouă" else "Make a new recovery key"
            val newRecoveryHint: String get() = if (ro) "Înlocuiește și cheia care criptează spațiul, ca copiile făcute înainte să nu poată citi nimic nou. Amprenta și PIN-ul se opresc. Backupurile mai vechi păstrează cheia lor veche." else "Also replaces the key that encrypts the space, so copies made before can't read anything new. Fingerprint and PIN turn off. Older backups keep their old key."
            val newRecoveryText: String get() = if (ro) "Cheia ta veche de recuperare încetează să funcționeze, iar spațiul primește o cheie de criptare nouă: o copie a spațiului făcută înainte (cu parola sau cheia veche) nu poate citi nimic din ce adaugi de acum. Deblocarea cu amprentă și PIN se opresc; reactivează-le după aceea. Introdu parola principală pentru a continua." else "Your old recovery key stops working, and the space gets a new encryption key: a copy of the space made before (with the old password or key) can't read anything you add from now on. Fingerprint and PIN unlock turn off; turn them on again afterwards. Enter your master password to continue."
            val newRecoveryTitle: String get() = if (ro) "Cheie de recuperare nouă" else "New recovery key"
            val passwordChanged: String get() = if (ro) "Parola principală a fost schimbată." else "Master password changed."
            val passwordSection: String get() = if (ro) "Parola principală și recuperarea" else "Master password and recovery"
            val replaceKeys: String get() = if (ro) "Cineva poate ști parola mea veche" else "Someone may know my old password"
            val replaceKeysHint: String get() = if (ro) "Înlocuiește și cheia care criptează spațiul, ca o copie făcută înainte să nu poată citi nimic nou. Primești o cheie de recuperare nouă, iar amprenta și PIN-ul se opresc până le activezi din nou." else "Also replaces the key that encrypts the space, so a copy of it made before can't read anything new. You get a new recovery key, and fingerprint and PIN turn off until you turn them on again."
            val restoreBackup: String get() = if (ro) "Restaurează sau îmbină un backup" else "Restore or merge a backup"
            val restoreBackupHint: String get() = if (ro) "Din acest sau alt Spațiu Privat. Necesită parola principală sau cheia de recuperare a acelui backup." else "From this or another Private Space. Needs that backup's master password or recovery key."
            fun seconds(count: Int): String = plural(
                count,
                if (ro) "{count} s" else "{count} s",
                if (ro) "{count} s" else "{count} s"
            )
            fun summary(active: Any, trash: Any): String = fill(if (ro) "Elemente: {active} · În coș: {trash}" else "Items: {active} · In the trash: {trash}", "active" to active, "trash" to trash)
            val title: String get() = if (ro) "Setările Spațiului Privat" else "Private Space settings"
            val unlockSection: String get() = if (ro) "Deblocare" else "Unlock"
        }

        object setup {
            val confirmPassword: String get() = if (ro) "Scrie-o din nou" else "Type it again"
            val create: String get() = if (ro) "Creează Spațiul Privat" else "Create Private Space"
            fun createFailed(error: Any): String = fill(if (ro) "Spațiul Privat nu a putut fi creat: {error}" else "Couldn't create the Private Space: {error}", "error" to error)
            val creating: String get() = if (ro) "Se criptează…" else "Encrypting…"
            val headline: String get() = if (ro) "Spațiul tău Privat" else "Your Private Space"
            val masterPassword: String get() = if (ro) "Parolă principală" else "Master password"
            val passwordIntro: String get() = if (ro) "Această parolă protejează tot ce e în Spațiul tău Privat și backupurile lui. Fă-o lungă și puternică. Mai târziu poți debloca cu amprenta sau un PIN scurt, dar backupurile au nevoie întotdeauna de această parolă." else "This password protects everything in your Private Space and its backups. Make it long and strong. You can unlock with a fingerprint or short PIN later, but backups always need this password."
            val passwordTip: String get() = if (ro) "Sfat: câteva cuvinte aleatorii cu un număr și un simbol sunt lungi, puternice și ușor de ținut minte, precum Tigru-Mov-Călărește-42-Bărci!" else "Tip: a few random words with a number and a symbol are long, strong and easy to remember, like Purple-Tiger-Rides-42-Boats!"
            val passwordTitle: String get() = if (ro) "Parolă principală" else "Master password"
            val pointBackups: String get() = if (ro) "Fă backupuri criptate și restaurează-le sau îmbină-le pe orice telefon. Un backup necesită parola principală completă." else "Make encrypted backups and restore or merge them on any phone. A backup needs the full master password."
            val pointEncrypted: String get() = if (ro) "Totul este criptat pe acest telefon cu parola ta principală (AES-256 + Argon2id)." else "Everything is encrypted on this phone with your master password (AES-256 + Argon2id)."
            val pointNoAi: String get() = if (ro) "Agenții AI, uneltele MCP și terminalul nu au nicio cale de intrare: nicio unealtă, niciun API, iar pagina le este ascunsă cât timp e deschisă. Terminalul poate vedea fișierele spațiului, dar ele conțin doar date criptate." else "AI agents, MCP tools and the terminal get no way in: no tool, no API, and the page is hidden from them while it is open. The terminal can see the space's files, but they hold only encrypted data."
            val pointNoRecovery: String get() = if (ro) "Nimeni nu îl poate deschide fără parola ta principală sau cheia de recuperare. Nici măcar dezvoltatorii AntiGem." else "Nobody can open it without your master password or recovery key. Not even AntiGem's developers."
            val pointQuick: String get() = if (ro) "Deschide-l rapid cu amprenta sau un PIN de 6+ cifre. Cheile lor rămân în cipul de securitate al telefonului." else "Open it quickly with your fingerprint or a 6+ digit PIN. Their keys stay in your phone's security chip."
            val pointTypes: String get() = if (ro) "Doar text: logins, chei API, coduri 2FA, chei SSH, servere, carduri, Wi-Fi și note." else "Text only: logins, API keys, 2FA codes, SSH keys, servers, cards, Wi-Fi and notes."
            val quickIntro: String get() = if (ro) "Deschide Spațiul Privat mai repede pe acest telefon. Deblocarea rapidă funcționează doar pe acest telefon și nu deschide niciodată un backup. Parola principală se mai cere din când în când, ca să nu o uiți." else "Open your Private Space faster on this phone. Quick unlock works only on this phone and never opens a backup. The master password is still asked from time to time, so you don't forget it."
            val quickTitle: String get() = if (ro) "Deblocare rapidă" else "Quick unlock"
            val restore: String get() = if (ro) "Restaurează dintr-un backup" else "Restore from a backup"
            fun ruleLength(count: Int): String = plural(
                count,
                if (ro) "Cel puțin {count} caracter" else "At least {count} character",
                if (ro) "Cel puțin {count} caractere" else "At least {count} characters"
            )
            val ruleMatch: String get() = if (ro) "Se potrivesc" else "Both match"
            val ruleMet: String get() = if (ro) "Gata" else "Done"
            val ruleNotMet: String get() = if (ro) "Încă nu" else "Not yet"
            val ruleStrong: String get() = if (ro) "Puternică sau foarte puternică" else "Strong or very strong"
            val subtitle: String get() = if (ro) "Un seif pentru parole, chei API, coduri 2FA, chei SSH și note private. Doar tu îl poți deschide." else "A safe for passwords, API keys, 2FA codes, SSH keys and private notes. Only you can open it."
        }

        object strength {
            val fair: String get() = if (ro) "Medie" else "Fair"
            fun label(level: Any, bits: Any): String = fill(if (ro) "{level} · circa {bits} biți" else "{level} · about {bits} bits", "level" to level, "bits" to bits)
            val strong: String get() = if (ro) "Puternică" else "Strong"
            val veryStrong: String get() = if (ro) "Foarte puternică" else "Very strong"
            val veryWeak: String get() = if (ro) "Foarte slabă" else "Very weak"
            val weak: String get() = if (ro) "Slabă" else "Weak"
        }

        val title: String get() = if (ro) "Spațiu Privat" else "Private Space"
        object type {
            val apiKey: String get() = if (ro) "Cheie API" else "API key"
            val card: String get() = if (ro) "Card" else "Card"
            val login: String get() = if (ro) "Login" else "Login"
            val note: String get() = if (ro) "Notă securizată" else "Secure note"
            val server: String get() = if (ro) "Server / bază de date" else "Server / database"
            val sshKey: String get() = if (ro) "Cheie SSH" else "SSH key"
            val wifi: String get() = if (ro) "Wi-Fi" else "Wi-Fi"
        }

    }

}

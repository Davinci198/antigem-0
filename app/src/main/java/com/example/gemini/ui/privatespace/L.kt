package com.example.gemini.ui.privatespace

import com.example.gemini.R

/**
 * Strings for the Private Space UI. English texts are copied verbatim from en.json; the Romanian ones are
 * translated here so the page has no dependency on the app-wide language tables or generated code.
 */
object L {
    @Volatile private var appContext: android.content.Context? = null

    fun init(context: android.content.Context) {
        appContext = context.applicationContext
    }

    private fun s(id: Int, fallback: String): String = appContext?.getString(id) ?: fallback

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
        val add: String get() = s(R.string.ps_common_add, "Add")
        val back: String get() = s(R.string.ps_common_back, "Back")
        val cancel: String get() = s(R.string.ps_common_cancel, "Cancel")
        val clear: String get() = s(R.string.ps_common_clear, "Clear")
        val collapse: String get() = s(R.string.ps_common_collapse, "Collapse")
        val continueText: String get() = s(R.string.ps_common_continuetext, "Continue")
        val copied: String get() = s(R.string.ps_common_copied, "Copied")
        val copy: String get() = s(R.string.ps_common_copy, "Copy")
        val dismiss: String get() = s(R.string.ps_common_dismiss, "Dismiss")
        val done: String get() = s(R.string.ps_common_done, "Done")
        val edit: String get() = s(R.string.ps_common_edit, "Edit")
        val expand: String get() = s(R.string.ps_common_expand, "Expand")
        val justNow: String get() = s(R.string.ps_common_justnow, "just now")
        val more: String get() = s(R.string.ps_common_more, "More")
        val ok: String get() = s(R.string.ps_common_ok, "OK")
        val open: String get() = s(R.string.ps_common_open, "Open")
        val save: String get() = s(R.string.ps_common_save, "Save")
        val search: String get() = s(R.string.ps_common_search, "Search")
        val settings: String get() = s(R.string.ps_common_settings, "Settings")
        val untitled: String get() = s(R.string.ps_common_untitled, "Untitled")
    }

    object privateSpace {
        object backup {
            val chooseWhere: String get() = s(R.string.ps_privatespace_backup_choosewhere, "Choose where to save")
            val createText: String get() = s(R.string.ps_privatespace_backup_createtext, "The backup file is encrypted. It opens only with your master password or recovery key, on any phone. Never with the PIN or fingerprint. Enter your master password to continue.")
            val createTitle: String get() = s(R.string.ps_privatespace_backup_createtitle, "Create a backup")
            val fromOtherSpace: String get() = s(R.string.ps_privatespace_backup_fromotherspace, "It was made from another Private Space (another phone or an older one).")
            val fromThisSpace: String get() = s(R.string.ps_privatespace_backup_fromthisspace, "It was made from this Private Space.")
            val itsMasterPassword: String get() = s(R.string.ps_privatespace_backup_itsmasterpassword, "The backup's master password")
            val merge: String get() = s(R.string.ps_privatespace_backup_merge, "Merge into my space")
            val mergeHint: String get() = s(R.string.ps_privatespace_backup_mergehint, "Adds what is new. When an item is in both, the newer change wins. Nothing is lost.")
            fun mergeResult(added: Any, updated: Any, unchanged: Any): String = fill(s(R.string.ps_privatespace_backup_mergeresult, "Merged: {added} added, {updated} updated, {unchanged} already up to date."), "added" to added, "updated" to updated, "unchanged" to unchanged)
            val notABackupText: String get() = s(R.string.ps_privatespace_backup_notabackuptext, "This file isn't a Private Space backup, or it is damaged.")
            val notABackupTitle: String get() = s(R.string.ps_privatespace_backup_notabackuptitle, "Not a Private Space backup")
            fun openText(date: Any): String = fill(s(R.string.ps_privatespace_backup_opentext, "Backup made {date}. Enter the master password its space had then, or its recovery key."), "date" to date)
            val openTitle: String get() = s(R.string.ps_privatespace_backup_opentitle, "Open backup")
            fun openedCount(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_backup_openedcount_one, "This backup has {count} item."),
                s(R.string.ps_privatespace_backup_openedcount_other, "This backup has {count} items.")
            )
            val openedTitle: String get() = s(R.string.ps_privatespace_backup_openedtitle, "Backup opened")
            val replace: String get() = s(R.string.ps_privatespace_backup_replace, "Replace everything")
            val replaceConfirmText: String get() = s(R.string.ps_privatespace_backup_replaceconfirmtext, "Everything now in your Private Space is replaced by the backup's items. Items that are only here are deleted.")
            val replaceConfirmTitle: String get() = s(R.string.ps_privatespace_backup_replaceconfirmtitle, "Replace everything?")
            val replaceHint: String get() = s(R.string.ps_privatespace_backup_replacehint, "Your items become exactly the backup's. Your master password and recovery key stay the same.")
            val replaceWord: String get() = s(R.string.ps_privatespace_backup_replaceword, "REPLACE")
            val replaced: String get() = s(R.string.ps_privatespace_backup_replaced, "Replaced with the backup.")
            val restored: String get() = s(R.string.ps_privatespace_backup_restored, "Private Space restored.")
            val saveFailed: String get() = s(R.string.ps_privatespace_backup_savefailed, "Couldn't save the backup.")
            val saved: String get() = s(R.string.ps_privatespace_backup_saved, "Backup saved.")
            val usePasswordInstead: String get() = s(R.string.ps_privatespace_backup_usepasswordinstead, "Use its master password instead")
            val useRecoveryInstead: String get() = s(R.string.ps_privatespace_backup_userecoveryinstead, "Use its recovery key instead")
            val wrongPassword: String get() = s(R.string.ps_privatespace_backup_wrongpassword, "Wrong password for this backup.")
        }

        object common {
            fun copiedClears(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_common_copiedclears_one, "Copied. It is cleared from the clipboard in {count} second."),
                s(R.string.ps_privatespace_common_copiedclears_other, "Copied. It is cleared from the clipboard in {count} seconds.")
            )
            fun copiedClearsKeyboard(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_common_copiedclearskeyboard_one, "Copied. It is cleared from the clipboard in {count} second. Your keyboard may still keep it in its clipboard history on this Android version."),
                s(R.string.ps_privatespace_common_copiedclearskeyboard_other, "Copied. It is cleared from the clipboard in {count} seconds. Your keyboard may still keep it in its clipboard history on this Android version.")
            )
            fun copiedClearsOldAndroid(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_common_copiedclearsoldandroid_one, "Copied. It is cleared from the clipboard in {count} second. On this Android version other apps can read the clipboard meanwhile."),
                s(R.string.ps_privatespace_common_copiedclearsoldandroid_other, "Copied. It is cleared from the clipboard in {count} seconds. On this Android version other apps can read the clipboard meanwhile.")
            )
            fun copyField(name: Any): String = fill(s(R.string.ps_privatespace_common_copyfield, "Copy {name}"), "name" to name)
            val hiddenValue: String get() = s(R.string.ps_privatespace_common_hiddenvalue, "Hidden value")
            val hideValue: String get() = s(R.string.ps_privatespace_common_hidevalue, "Hide")
            val showValue: String get() = s(R.string.ps_privatespace_common_showvalue, "Show")
            fun typeToConfirm(word: Any): String = fill(s(R.string.ps_privatespace_common_typetoconfirm, "Type {word} to confirm"), "word" to word)
        }

        object field {
            val cardNumber: String get() = s(R.string.ps_privatespace_field_cardnumber, "Card number")
            val cardPin: String get() = s(R.string.ps_privatespace_field_cardpin, "Card PIN")
            val cardholder: String get() = s(R.string.ps_privatespace_field_cardholder, "Name on card")
            val cvv: String get() = s(R.string.ps_privatespace_field_cvv, "Security code (CVV)")
            val database: String get() = s(R.string.ps_privatespace_field_database, "Database")
            val envVar: String get() = s(R.string.ps_privatespace_field_envvar, "Environment variable")
            val expires: String get() = s(R.string.ps_privatespace_field_expires, "Expires")
            val expiry: String get() = s(R.string.ps_privatespace_field_expiry, "Expiry date")
            val host: String get() = s(R.string.ps_privatespace_field_host, "Host")
            val key: String get() = s(R.string.ps_privatespace_field_key, "Key")
            val network: String get() = s(R.string.ps_privatespace_field_network, "Network name")
            val passphrase: String get() = s(R.string.ps_privatespace_field_passphrase, "Passphrase")
            val password: String get() = s(R.string.ps_privatespace_field_password, "Password")
            val port: String get() = s(R.string.ps_privatespace_field_port, "Port")
            val privateKey: String get() = s(R.string.ps_privatespace_field_privatekey, "Private key")
            val publicKey: String get() = s(R.string.ps_privatespace_field_publickey, "Public key")
            val security: String get() = s(R.string.ps_privatespace_field_security, "Security type")
            val service: String get() = s(R.string.ps_privatespace_field_service, "Service")
            val totp: String get() = s(R.string.ps_privatespace_field_totp, "2FA secret")
            val unnamed: String get() = s(R.string.ps_privatespace_field_unnamed, "Field")
            val username: String get() = s(R.string.ps_privatespace_field_username, "Username or email")
            val website: String get() = s(R.string.ps_privatespace_field_website, "Website or app")
        }

        object gen {
            val again: String get() = s(R.string.ps_privatespace_gen_again, "New password")
            val avoidSimilar: String get() = s(R.string.ps_privatespace_gen_avoidsimilar, "Avoid look-alikes (l, 1, O, 0)")
            val digits: String get() = s(R.string.ps_privatespace_gen_digits, "Numbers (0-9)")
            fun length(count: Any): String = fill(s(R.string.ps_privatespace_gen_length, "Length: {count}"), "count" to count)
            val lower: String get() = s(R.string.ps_privatespace_gen_lower, "Small letters (a-z)")
            val symbols: String get() = s(R.string.ps_privatespace_gen_symbols, "Symbols (!@#…)")
            val title: String get() = s(R.string.ps_privatespace_gen_title, "Password generator")
            val upper: String get() = s(R.string.ps_privatespace_gen_upper, "Capital letters (A-Z)")
            val use: String get() = s(R.string.ps_privatespace_gen_use, "Use it")
        }

        object item {
            val addField: String get() = s(R.string.ps_privatespace_item_addfield, "Add field")
            fun created(date: Any): String = fill(s(R.string.ps_privatespace_item_created, "Created {date}"), "date" to date)
            val deleteForever: String get() = s(R.string.ps_privatespace_item_deleteforever, "Delete forever")
            val deleteForeverText: String get() = s(R.string.ps_privatespace_item_deleteforevertext, "This item is deleted for good. Backups you made earlier still have it.")
            val deleteForeverTitle: String get() = s(R.string.ps_privatespace_item_deleteforevertitle, "Delete forever?")
            val discard: String get() = s(R.string.ps_privatespace_item_discard, "Discard")
            val discardText: String get() = s(R.string.ps_privatespace_item_discardtext, "Your changes to this item are not saved yet.")
            val discardTitle: String get() = s(R.string.ps_privatespace_item_discardtitle, "Discard changes?")
            val editTitle: String get() = s(R.string.ps_privatespace_item_edittitle, "Edit")
            val fieldName: String get() = s(R.string.ps_privatespace_item_fieldname, "Field name")
            fun history(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_item_history_one, "Old value ({count})"),
                s(R.string.ps_privatespace_item_history_other, "Old values ({count})")
            )
            fun historyEntry(field: Any, date: Any): String = fill(s(R.string.ps_privatespace_item_historyentry, "{field} · used until {date}"), "field" to field, "date" to date)
            val inTrashNote: String get() = s(R.string.ps_privatespace_item_intrashnote, "This item is in the trash.")
            val keepEditing: String get() = s(R.string.ps_privatespace_item_keepediting, "Keep editing")
            val makeFavorite: String get() = s(R.string.ps_privatespace_item_makefavorite, "Add to favorites")
            val moveToTrash: String get() = s(R.string.ps_privatespace_item_movetotrash, "Move to trash")
            val movedToTrash: String get() = s(R.string.ps_privatespace_item_movedtotrash, "Moved to the trash")
            fun newTitle(type: Any): String = fill(s(R.string.ps_privatespace_item_newtitle, "New {type}"), "type" to type)
            val notes: String get() = s(R.string.ps_privatespace_item_notes, "Notes")
            fun removeField(name: Any): String = fill(s(R.string.ps_privatespace_item_removefield, "Remove {name}"), "name" to name)
            val restore: String get() = s(R.string.ps_privatespace_item_restore, "Restore")
            val restored: String get() = s(R.string.ps_privatespace_item_restored, "Restored")
            val tags: String get() = s(R.string.ps_privatespace_item_tags, "Tags")
            val tagsHint: String get() = s(R.string.ps_privatespace_item_tagshint, "work, github, server")
            val title: String get() = s(R.string.ps_privatespace_item_title, "Title")
            val totpHint: String get() = s(R.string.ps_privatespace_item_totphint, "Paste the setup key or the otpauth:// link from the site's 2FA setup")
            val totpInvalid: String get() = s(R.string.ps_privatespace_item_totpinvalid, "This isn't a valid 2FA setup key.")
            val unfavorite: String get() = s(R.string.ps_privatespace_item_unfavorite, "Remove from favorites")
            fun updated(date: Any): String = fill(s(R.string.ps_privatespace_item_updated, "Changed {date}"), "date" to date)
        }

        object kind {
            val multiline: String get() = s(R.string.ps_privatespace_kind_multiline, "Long text")
            val secret: String get() = s(R.string.ps_privatespace_kind_secret, "Hidden (password, key)")
            val secretMultiline: String get() = s(R.string.ps_privatespace_kind_secretmultiline, "Hidden long text")
            val text: String get() = s(R.string.ps_privatespace_kind_text, "Text")
            val totp: String get() = s(R.string.ps_privatespace_kind_totp, "2FA code")
            val url: String get() = s(R.string.ps_privatespace_kind_url, "Link")
        }

        object list {
            val add: String get() = s(R.string.ps_privatespace_list_add, "Add")
            val all: String get() = s(R.string.ps_privatespace_list_all, "All")
            fun deletedAgo(time: Any): String = fill(s(R.string.ps_privatespace_list_deletedago, "Deleted {time}"), "time" to time)
            val empty: String get() = s(R.string.ps_privatespace_list_empty, "Nothing here yet")
            val emptyHint: String get() = s(R.string.ps_privatespace_list_emptyhint, "Tap + to add a login, API key, 2FA code, SSH key or note.")
            val emptyTrash: String get() = s(R.string.ps_privatespace_list_emptytrash, "Empty trash")
            val emptyTrashText: String get() = s(R.string.ps_privatespace_list_emptytrashtext, "Everything in the trash is deleted for good.")
            val emptyTrashTitle: String get() = s(R.string.ps_privatespace_list_emptytrashtitle, "Empty the trash?")
            val everything: String get() = s(R.string.ps_privatespace_list_everything, "Everything")
            val favorite: String get() = s(R.string.ps_privatespace_list_favorite, "Favorite")
            val favorites: String get() = s(R.string.ps_privatespace_list_favorites, "Favorites")
            val lockNow: String get() = s(R.string.ps_privatespace_list_locknow, "Lock now")
            fun noMatches(query: Any): String = fill(s(R.string.ps_privatespace_list_nomatches, "Nothing matches “{query}”"), "query" to query)
            val search: String get() = s(R.string.ps_privatespace_list_search, "Search Private Space")
            val sortName: String get() = s(R.string.ps_privatespace_list_sortname, "Sort by name")
            val sortRecent: String get() = s(R.string.ps_privatespace_list_sortrecent, "Sort by last change")
            val trash: String get() = s(R.string.ps_privatespace_list_trash, "Trash")
            val trashEmpty: String get() = s(R.string.ps_privatespace_list_trashempty, "The trash is empty")
            val trashInfo: String get() = s(R.string.ps_privatespace_list_trashinfo, "Items stay in the trash for 30 days.")
        }

        object lock {
            val deleteDigit: String get() = s(R.string.ps_privatespace_lock_deletedigit, "Delete digit")
            val enterPassword: String get() = s(R.string.ps_privatespace_lock_enterpassword, "Enter your master password")
            val enterPin: String get() = s(R.string.ps_privatespace_lock_enterpin, "Enter your PIN")
            val enterRecovery: String get() = s(R.string.ps_privatespace_lock_enterrecovery, "Enter your recovery key")
            val eraseConfirm: String get() = s(R.string.ps_privatespace_lock_eraseconfirm, "Delete everything")
            val eraseText: String get() = s(R.string.ps_privatespace_lock_erasetext, "Everything in your Private Space is deleted for good. Do this only if you lost both your master password and your recovery key. Backups you saved are not touched.")
            val eraseTitle: String get() = s(R.string.ps_privatespace_lock_erasetitle, "Delete Private Space?")
            val eraseWord: String get() = s(R.string.ps_privatespace_lock_eraseword, "DELETE")
            val fingerprintFailed: String get() = s(R.string.ps_privatespace_lock_fingerprintfailed, "Fingerprint unlock failed. Use your PIN or master password.")
            val fingerprintTitle: String get() = s(R.string.ps_privatespace_lock_fingerprinttitle, "Unlock Private Space")
            val forgotPassword: String get() = s(R.string.ps_privatespace_lock_forgotpassword, "Forgot the master password? Use the recovery key")
            val locked: String get() = s(R.string.ps_privatespace_lock_locked, "Private Space is locked")
            val lostBoth: String get() = s(R.string.ps_privatespace_lock_lostboth, "Lost both? Delete and start over")
            fun masterDue(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_lock_masterdue_one, "Your master password is asked every day so you don't forget it. Fingerprint and PIN work again after you enter it."),
                s(R.string.ps_privatespace_lock_masterdue_other, "Your master password is asked every {count} days so you don't forget it. Fingerprint and PIN work again after you enter it.")
            )
            val noticeFingerprintChanged: String get() = s(R.string.ps_privatespace_lock_noticefingerprintchanged, "Fingerprints on this phone changed, so fingerprint unlock was turned off. Unlock with your master password, then turn it on again in settings.")
            fun noticePinLockedOut(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_lock_noticepinlockedout_one, "Wrong PIN {count} time: the PIN was turned off and its key deleted from the security chip. Unlock with your master password and set a new PIN in settings."),
                s(R.string.ps_privatespace_lock_noticepinlockedout_other, "Wrong PIN {count} times: the PIN was turned off and its key deleted from the security chip. Unlock with your master password and set a new PIN in settings.")
            )
            fun noticePinOutside(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_lock_noticepinoutside_one, "{count} PIN try was made outside AntiGem's PIN pad since your last PIN unlock. If it wasn't you, an app or AI agent on this phone is guessing your PIN: change your PIN and make a new recovery key in settings."),
                s(R.string.ps_privatespace_lock_noticepinoutside_other, "{count} PIN tries were made outside AntiGem's PIN pad since your last PIN unlock. If it wasn't you, an app or AI agent on this phone is guessing your PIN: change your PIN and make a new recovery key in settings.")
            )
            val noticeTampered: String get() = s(R.string.ps_privatespace_lock_noticetampered, "Fingerprint and PIN unlock were turned off: a Private Space key in the security chip was replaced outside AntiGem. Unlock with your master password. If you didn't do this, an app or AI agent on this phone is tampering with Private Space: make a new recovery key in settings, and check what your agents are allowed to run.")
            fun pinDigitsEntered(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_lock_pindigitsentered_one, "{count} digit entered"),
                s(R.string.ps_privatespace_lock_pindigitsentered_other, "{count} digits entered")
            )
            val recoveryKey: String get() = s(R.string.ps_privatespace_lock_recoverykey, "Recovery key")
            fun triesLeft(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_lock_triesleft_one, "{count} try left before the PIN turns off"),
                s(R.string.ps_privatespace_lock_triesleft_other, "{count} tries left before the PIN turns off")
            )
            val unlock: String get() = s(R.string.ps_privatespace_lock_unlock, "Unlock")
            val unlocking: String get() = s(R.string.ps_privatespace_lock_unlocking, "Unlocking…")
            val useFingerprint: String get() = s(R.string.ps_privatespace_lock_usefingerprint, "Use fingerprint")
            val usePassword: String get() = s(R.string.ps_privatespace_lock_usepassword, "Use master password")
            val usePin: String get() = s(R.string.ps_privatespace_lock_usepin, "Use PIN")
            val wrongPassword: String get() = s(R.string.ps_privatespace_lock_wrongpassword, "Wrong master password.")
            fun wrongPin(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_lock_wrongpin_one, "Wrong PIN. {count} try left."),
                s(R.string.ps_privatespace_lock_wrongpin_other, "Wrong PIN. {count} tries left.")
            )
            val wrongRecovery: String get() = s(R.string.ps_privatespace_lock_wrongrecovery, "That recovery key doesn't open it.")
        }

        object quick {
            val changePin: String get() = s(R.string.ps_privatespace_quick_changepin, "Change PIN")
            val choosePin: String get() = s(R.string.ps_privatespace_quick_choosepin, "Choose a PIN")
            val confirmPin: String get() = s(R.string.ps_privatespace_quick_confirmpin, "Enter the PIN again")
            val fingerprint: String get() = s(R.string.ps_privatespace_quick_fingerprint, "Fingerprint")
            fun fingerprintFailed(error: Any): String = fill(s(R.string.ps_privatespace_quick_fingerprintfailed, "Couldn't turn fingerprint unlock on. {error}"), "error" to error)
            val fingerprintNoHardware: String get() = s(R.string.ps_privatespace_quick_fingerprintnohardware, "This phone has no strong fingerprint or face sensor.")
            val fingerprintNoScreenLock: String get() = s(R.string.ps_privatespace_quick_fingerprintnoscreenlock, "Set a screen lock on the phone first.")
            val fingerprintNoneEnrolled: String get() = s(R.string.ps_privatespace_quick_fingerprintnoneenrolled, "Add a fingerprint in the phone's settings first.")
            val fingerprintOffHint: String get() = s(R.string.ps_privatespace_quick_fingerprintoffhint, "Unlock with your fingerprint. Its key lives in the security chip and works only after a real touch.")
            val fingerprintOldAndroid: String get() = s(R.string.ps_privatespace_quick_fingerprintoldandroid, "Needs Android 9 or newer.")
            val fingerprintOn: String get() = s(R.string.ps_privatespace_quick_fingerprinton, "Fingerprint unlock is on.")
            val fingerprintOnHint: String get() = s(R.string.ps_privatespace_quick_fingerprintonhint, "On. A new fingerprint added to the phone turns it off for safety.")
            val fingerprintPromptSubtitle: String get() = s(R.string.ps_privatespace_quick_fingerprintpromptsubtitle, "Private Space")
            val fingerprintPromptTitle: String get() = s(R.string.ps_privatespace_quick_fingerprintprompttitle, "Turn on fingerprint unlock")
            val pin: String get() = s(R.string.ps_privatespace_quick_pin, "Quick PIN")
            val pinFailed: String get() = s(R.string.ps_privatespace_quick_pinfailed, "Couldn't set the PIN on this phone.")
            val pinMismatch: String get() = s(R.string.ps_privatespace_quick_pinmismatch, "The PINs didn't match. Start again.")
            fun pinOffHint(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_quick_pinoffhint_one, "6 or more digits on AntiGem's own keypad. After {count} wrong try the security chip deletes its key, for any app or tool."),
                s(R.string.ps_privatespace_quick_pinoffhint_other, "6 or more digits on AntiGem's own keypad. After {count} wrong tries the security chip deletes its key, for any app or tool.")
            )
            val pinOldAndroid: String get() = s(R.string.ps_privatespace_quick_pinoldandroid, "Needs Android 12 or newer (the security chip has to limit the tries).")
            fun pinOnHint(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_quick_pinonhint_one, "On. The security chip allows {count} wrong try, then only the master password opens it."),
                s(R.string.ps_privatespace_quick_pinonhint_other, "On. The security chip allows {count} wrong tries, then only the master password opens it.")
            )
            fun pinRules(min: Any, max: Any): String = fill(s(R.string.ps_privatespace_quick_pinrules, "{min} to {max} digits, not an easy pattern like 123456, 121212, 123321 or 147258."), "min" to min, "max" to max)
            val pinSet: String get() = s(R.string.ps_privatespace_quick_pinset, "Quick PIN is on.")
            val pinTooSimple: String get() = s(R.string.ps_privatespace_quick_pintoosimple, "That PIN is too easy to guess. Pick another one.")
        }

        object recovery {
            val confirmSaved: String get() = s(R.string.ps_privatespace_recovery_confirmsaved, "I saved my recovery key somewhere safe")
            val fileName: String get() = s(R.string.ps_privatespace_recovery_filename, "AntiGem-Private-Space-Recovery-Key")
            val fileOnPhone: String get() = s(R.string.ps_privatespace_recovery_fileonphone, "That place is on this phone, where AI agents in the terminal can read files, so the key was not saved there. Pick Google Drive or another place off the phone, or write the key on paper.")
            val fileSaved: String get() = s(R.string.ps_privatespace_recovery_filesaved, "Saved")
            fun fileText(key: Any, date: Any): String = fill(s(R.string.ps_privatespace_recovery_filetext, "AntiGem Private Space recovery key\n\n{key}\n\nMade: {date}\n\nThis key opens your Private Space and its backups if you forget the master password.\nKeep it somewhere safe. Anyone with this key and a backup can open it.\n"), "key" to key, "date" to date)
            val intro: String get() = s(R.string.ps_privatespace_recovery_intro, "If you forget your master password, this key opens your Private Space and its backups. Write it on paper or keep it somewhere safe off this phone (AI agents in the terminal can read the phone's files). It is shown only now.")
            val newPasswordIntro: String get() = s(R.string.ps_privatespace_recovery_newpasswordintro, "You opened your Private Space with the recovery key. Pick a new master password now. Your recovery key keeps working.")
            val newPasswordTitle: String get() = s(R.string.ps_privatespace_recovery_newpasswordtitle, "New master password")
            val saveFile: String get() = s(R.string.ps_privatespace_recovery_savefile, "Save as file")
            val title: String get() = s(R.string.ps_privatespace_recovery_title, "Your recovery key")
            val warning: String get() = s(R.string.ps_privatespace_recovery_warning, "Anyone with this key can open your Private Space. Keep it off this phone: AI agents in the terminal can read every file on the phone's storage, and with this key they could open the space. Don't paste it into a chat or a note. \"Save as file\" only accepts places off the phone, like Google Drive. Copying puts it on the clipboard for a short time.")
        }

        object settings {
            val aboutSection: String get() = s(R.string.ps_privatespace_settings_aboutsection, "Security")
            val autoLock: String get() = s(R.string.ps_privatespace_settings_autolock, "Lock after leaving")
            val autoLockHint: String get() = s(R.string.ps_privatespace_settings_autolockhint, "How long after you leave this page or the app it locks. It also locks when the screen turns off.")
            val backupSection: String get() = s(R.string.ps_privatespace_settings_backupsection, "Backups")
            val changePassword: String get() = s(R.string.ps_privatespace_settings_changepassword, "Change master password")
            val changePasswordHint: String get() = s(R.string.ps_privatespace_settings_changepasswordhint, "Quick unlock keeps working, unless you also replace the keys. Older backups keep their old password.")
            val changePasswordText: String get() = s(R.string.ps_privatespace_settings_changepasswordtext, "Enter your current master password, then the new one. Backups you made before still open with the password they were made with.")
            val clipboard: String get() = s(R.string.ps_privatespace_settings_clipboard, "Clear copied items after")
            val clipboardHint: String get() = s(R.string.ps_privatespace_settings_clipboardhint, "A copied password or key is wiped from the clipboard after this time.")
            val createBackup: String get() = s(R.string.ps_privatespace_settings_createbackup, "Create a backup")
            val createBackupHint: String get() = s(R.string.ps_privatespace_settings_createbackuphint, "An encrypted file you can keep anywhere. Opens only with the master password or recovery key.")
            val currentPassword: String get() = s(R.string.ps_privatespace_settings_currentpassword, "Current master password")
            val currentWrong: String get() = s(R.string.ps_privatespace_settings_currentwrong, "The current master password is wrong.")
            val dangerSection: String get() = s(R.string.ps_privatespace_settings_dangersection, "Danger zone")
            fun days(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_settings_days_one, "{count} day"),
                s(R.string.ps_privatespace_settings_days_other, "{count} days")
            )
            val deleteConfirm: String get() = s(R.string.ps_privatespace_settings_deleteconfirm, "Delete")
            val deleteSpace: String get() = s(R.string.ps_privatespace_settings_deletespace, "Delete Private Space")
            val deleteSpaceHint: String get() = s(R.string.ps_privatespace_settings_deletespacehint, "Deletes everything on this phone. Backups you saved are not touched.")
            val deleteText: String get() = s(R.string.ps_privatespace_settings_deletetext, "Everything in your Private Space on this phone is deleted for good, with its fingerprint and PIN keys. Enter your master password to confirm.")
            val deleteTitle: String get() = s(R.string.ps_privatespace_settings_deletetitle, "Delete Private Space?")
            val generatorHint: String get() = s(R.string.ps_privatespace_settings_generatorhint, "Make a strong random password and copy it.")
            fun hours(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_settings_hours_one, "{count} hour"),
                s(R.string.ps_privatespace_settings_hours_other, "{count} hours")
            )
            val howProtected: String get() = s(R.string.ps_privatespace_settings_howprotected, "How Private Space is protected")
            val howProtectedText: String get() = s(R.string.ps_privatespace_settings_howprotectedtext, "• Everything is encrypted with AES-256-GCM using a random space key.\n• The space key is locked with your master password through Argon2id (slow on purpose, so guessing is very costly) and with your recovery key.\n• Fingerprint and PIN keys live in the phone's security chip and never leave it. The chip allows only a few wrong PINs, for any app or tool, and tells AntiGem about tries made past its PIN pad.\n• Private Space has no MCP tool and no bridge API, and it is never put in a chat. AI agents in the terminal can only see encrypted files.\n• While this page is open, screenshots and screen recording are blocked, the page is hidden from phone-control tools and screen readers other than real accessibility tools, and AntiGem's phone-control tools refuse to work.\n• Copied secrets are hidden from the terminal's clipboard command and from mini apps, and wiped after the time you set. Keyboards don't learn what you type here.\n• \"Make a new recovery key\" (or replacing the keys when changing the password) also replaces the space key, so an old copy of the space can't read anything new.\n• Backups open only with the master password or recovery key, on any phone.\n• If you lose both the master password and the recovery key, nobody can open it.")
            val immediately: String get() = s(R.string.ps_privatespace_settings_immediately, "At once")
            val lockSection: String get() = s(R.string.ps_privatespace_settings_locksection, "Locking")
            val masterEvery: String get() = s(R.string.ps_privatespace_settings_masterevery, "Ask for the master password every")
            val masterEveryHint: String get() = s(R.string.ps_privatespace_settings_mastereveryhint, "Fingerprint and PIN pause until you type it, so you never forget it.")
            fun minutes(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_settings_minutes_one, "{count} min"),
                s(R.string.ps_privatespace_settings_minutes_other, "{count} min")
            )
            val newPassword: String get() = s(R.string.ps_privatespace_settings_newpassword, "New master password")
            val newRecovery: String get() = s(R.string.ps_privatespace_settings_newrecovery, "Make a new recovery key")
            val newRecoveryHint: String get() = s(R.string.ps_privatespace_settings_newrecoveryhint, "Also replaces the key that encrypts the space, so copies made before can't read anything new. Fingerprint and PIN turn off. Older backups keep their old key.")
            val newRecoveryText: String get() = s(R.string.ps_privatespace_settings_newrecoverytext, "Your old recovery key stops working, and the space gets a new encryption key: a copy of the space made before (with the old password or key) can't read anything you add from now on. Fingerprint and PIN unlock turn off; turn them on again afterwards. Enter your master password to continue.")
            val newRecoveryTitle: String get() = s(R.string.ps_privatespace_settings_newrecoverytitle, "New recovery key")
            val passwordChanged: String get() = s(R.string.ps_privatespace_settings_passwordchanged, "Master password changed.")
            val passwordSection: String get() = s(R.string.ps_privatespace_settings_passwordsection, "Master password and recovery")
            val replaceKeys: String get() = s(R.string.ps_privatespace_settings_replacekeys, "Someone may know my old password")
            val replaceKeysHint: String get() = s(R.string.ps_privatespace_settings_replacekeyshint, "Also replaces the key that encrypts the space, so a copy of it made before can't read anything new. You get a new recovery key, and fingerprint and PIN turn off until you turn them on again.")
            val restoreBackup: String get() = s(R.string.ps_privatespace_settings_restorebackup, "Restore or merge a backup")
            val restoreBackupHint: String get() = s(R.string.ps_privatespace_settings_restorebackuphint, "From this or another Private Space. Needs that backup's master password or recovery key.")
            fun seconds(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_settings_seconds_one, "{count} s"),
                s(R.string.ps_privatespace_settings_seconds_other, "{count} s")
            )
            fun summary(active: Any, trash: Any): String = fill(s(R.string.ps_privatespace_settings_summary, "Items: {active} · In the trash: {trash}"), "active" to active, "trash" to trash)
            val title: String get() = s(R.string.ps_privatespace_settings_title, "Private Space settings")
            val unlockSection: String get() = s(R.string.ps_privatespace_settings_unlocksection, "Unlock")
        }

        object setup {
            val confirmPassword: String get() = s(R.string.ps_privatespace_setup_confirmpassword, "Type it again")
            val create: String get() = s(R.string.ps_privatespace_setup_create, "Create Private Space")
            fun createFailed(error: Any): String = fill(s(R.string.ps_privatespace_setup_createfailed, "Couldn't create the Private Space: {error}"), "error" to error)
            val creating: String get() = s(R.string.ps_privatespace_setup_creating, "Encrypting…")
            val headline: String get() = s(R.string.ps_privatespace_setup_headline, "Your Private Space")
            val masterPassword: String get() = s(R.string.ps_privatespace_setup_masterpassword, "Master password")
            val passwordIntro: String get() = s(R.string.ps_privatespace_setup_passwordintro, "This password protects everything in your Private Space and its backups. Make it long and strong. You can unlock with a fingerprint or short PIN later, but backups always need this password.")
            val passwordTip: String get() = s(R.string.ps_privatespace_setup_passwordtip, "Tip: a few random words with a number and a symbol are long, strong and easy to remember, like Purple-Tiger-Rides-42-Boats!")
            val passwordTitle: String get() = s(R.string.ps_privatespace_setup_passwordtitle, "Master password")
            val pointBackups: String get() = s(R.string.ps_privatespace_setup_pointbackups, "Make encrypted backups and restore or merge them on any phone. A backup needs the full master password.")
            val pointEncrypted: String get() = s(R.string.ps_privatespace_setup_pointencrypted, "Everything is encrypted on this phone with your master password (AES-256 + Argon2id).")
            val pointNoAi: String get() = s(R.string.ps_privatespace_setup_pointnoai, "AI agents, MCP tools and the terminal get no way in: no tool, no API, and the page is hidden from them while it is open. The terminal can see the space's files, but they hold only encrypted data.")
            val pointNoRecovery: String get() = s(R.string.ps_privatespace_setup_pointnorecovery, "Nobody can open it without your master password or recovery key. Not even AntiGem's developers.")
            val pointQuick: String get() = s(R.string.ps_privatespace_setup_pointquick, "Open it quickly with your fingerprint or a 6+ digit PIN. Their keys stay in your phone's security chip.")
            val pointTypes: String get() = s(R.string.ps_privatespace_setup_pointtypes, "Text only: logins, API keys, 2FA codes, SSH keys, servers, cards, Wi-Fi and notes.")
            val quickIntro: String get() = s(R.string.ps_privatespace_setup_quickintro, "Open your Private Space faster on this phone. Quick unlock works only on this phone and never opens a backup. The master password is still asked from time to time, so you don't forget it.")
            val quickTitle: String get() = s(R.string.ps_privatespace_setup_quicktitle, "Quick unlock")
            val restore: String get() = s(R.string.ps_privatespace_setup_restore, "Restore from a backup")
            fun ruleLength(count: Int): String = plural(
                count,
                s(R.string.ps_privatespace_setup_rulelength_one, "At least {count} character"),
                s(R.string.ps_privatespace_setup_rulelength_other, "At least {count} characters")
            )
            val ruleMatch: String get() = s(R.string.ps_privatespace_setup_rulematch, "Both match")
            val ruleMet: String get() = s(R.string.ps_privatespace_setup_rulemet, "Done")
            val ruleNotMet: String get() = s(R.string.ps_privatespace_setup_rulenotmet, "Not yet")
            val ruleStrong: String get() = s(R.string.ps_privatespace_setup_rulestrong, "Strong or very strong")
            val subtitle: String get() = s(R.string.ps_privatespace_setup_subtitle, "A safe for passwords, API keys, 2FA codes, SSH keys and private notes. Only you can open it.")
        }

        object strength {
            val fair: String get() = s(R.string.ps_privatespace_strength_fair, "Fair")
            fun label(level: Any, bits: Any): String = fill(s(R.string.ps_privatespace_strength_label, "{level} · about {bits} bits"), "level" to level, "bits" to bits)
            val strong: String get() = s(R.string.ps_privatespace_strength_strong, "Strong")
            val veryStrong: String get() = s(R.string.ps_privatespace_strength_verystrong, "Very strong")
            val veryWeak: String get() = s(R.string.ps_privatespace_strength_veryweak, "Very weak")
            val weak: String get() = s(R.string.ps_privatespace_strength_weak, "Weak")
        }

        val title: String get() = s(R.string.ps_privatespace_title, "Private Space")
        object type {
            val apiKey: String get() = s(R.string.ps_privatespace_type_apikey, "API key")
            val card: String get() = s(R.string.ps_privatespace_type_card, "Card")
            val login: String get() = s(R.string.ps_privatespace_type_login, "Login")
            val note: String get() = s(R.string.ps_privatespace_type_note, "Secure note")
            val server: String get() = s(R.string.ps_privatespace_type_server, "Server / database")
            val sshKey: String get() = s(R.string.ps_privatespace_type_sshkey, "SSH key")
            val wifi: String get() = s(R.string.ps_privatespace_type_wifi, "Wi-Fi")
        }

    }

}

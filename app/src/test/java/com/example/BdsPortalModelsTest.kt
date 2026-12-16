package com.example

import com.example.data.firebase.CipDocument
import com.example.data.firebase.CipKategorie
import com.example.data.firebase.ObyvatelDocument
import com.example.data.firebase.normalizeKartaCislo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BdsPortalModelsTest {

    @Test
    fun `normalizeKartaCislo strips spaces and leading zeros`() {
        assertEquals("24853086", normalizeKartaCislo("24853086"))
        assertEquals("24853086", normalizeKartaCislo(" 0024853086 "))
        assertEquals("24605998", normalizeKartaCislo("0 24 605 998"))
        assertEquals("0", normalizeKartaCislo("0000"))
        assertEquals("", normalizeKartaCislo("   "))
        assertEquals("", normalizeKartaCislo("AB:CD"))
    }

    @Test
    fun `CipDocument toFullMap preserves null bytId and required fields`() {
        val chip = CipDocument(
            kartaCislo = "24853086",
            systemId = 12L,
            bytId = "857-BYT-21",
            cp = "857",
            puvodniOznaceni = "BYT 21",
            kategorie = CipKategorie.BYT.rawValue,
            aktivni = true,
            platnostOd = "2026-01-01",
            platnostDo = "",
            poznamka = "Hlavní čip",
            revizeNutna = false
        )
        val map = chip.toFullMap()
        assertEquals("24853086", map["kartaCislo"])
        assertEquals(12L, map["systemId"])
        assertEquals("857-BYT-21", map["bytId"])
        assertEquals("857", map["cp"])
        assertEquals("byt", map["kategorie"])
        assertEquals(true, map["aktivni"])
        assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), map["updatedAt"])

        val reserve = chip.copy(bytId = "  ", kategorie = CipKategorie.REZERVA.rawValue)
        assertNull(reserve.toFullMap()["bytId"])
        assertEquals(CipKategorie.REZERVA, reserve.resolvedKategorie)
    }

    @Test
    fun `ObyvatelDocument deduplicates phones and formats cpAndProstorLabel`() {
        val ob = ObyvatelDocument(
            bytId = "857-BYT-21",
            cp = "857",
            prostor = "Byt 21",
            typProstoru = "byt",
            cisloProstoru = 21,
            uzivatel = "Jan Novák",
            vztah = "družstevník",
            podlazi = 3,
            telefon = "+420 777 111 222",
            dalsiTelefony = listOf("+420 777 111 222", "+420 602 333 444", "  "),
            email = "jan@novak.cz",
            pocetOsob = 2
        )

        assertEquals("Vchod 857 • Byt 21", ob.cpAndProstorLabel)
        assertEquals(listOf("+420 777 111 222", "+420 602 333 444"), ob.allPhones)
    }

    @Test
    fun `fromMap safely coerces numeric cp kartaCislo and Timestamp fields`() {
        val ts = com.google.firebase.Timestamp(1767225600L, 0)
        val cip = CipDocument.fromMap(
            docId = "24853086",
            data = mapOf(
                "kartaCislo" to 24853086L,
                "systemId" to "15",
                "cp" to 857L,
                "aktivni" to 1L,
                "platnostOd" to ts,
                "revizeNutna" to "false",
                "updatedAt" to ts
            )
        )
        assertEquals("24853086", cip.kartaCislo)
        assertEquals(15L, cip.systemId)
        assertEquals("857", cip.cp)
        assertEquals(true, cip.aktivni)
        assertEquals("2026-01-01", cip.platnostOd)
        assertEquals(false, cip.revizeNutna)
        assertEquals(ts, cip.updatedAt)

        val cipInvalidTimestamp = CipDocument.fromMap(
            docId = "24853086",
            data = mapOf("updatedAt" to "2026-12-02T10:00:00Z")
        )
        assertNull(cipInvalidTimestamp.updatedAt)

        val ob = ObyvatelDocument.fromMap(
            docId = "857-BYT-21",
            data = mapOf(
                "cp" to 857.0,
                "prostor" to "Byt 21",
                "cisloProstoru" to "21",
                "telefon" to 777111222L,
                "dalsiTelefony" to "602333444, 777111222"
            )
        )
        assertEquals("857-BYT-21", ob.bytId)
        assertEquals("857", ob.cp)
        assertEquals(21, ob.cisloProstoru)
        assertEquals("777111222", ob.telefon)
        assertEquals(listOf("777111222", "602333444"), ob.allPhones)
    }

    @Test
    fun `PortalDatabaseUiState points to shared BDS portal database`() {
        val state = com.example.data.firebase.PortalDatabaseUiState()
        assertEquals("bds-portal-b2278", state.projectId)
        assertEquals(
            "ai-studio-bdsportl-4a9a5079-083b-41be-b8b4-ebf5ceeae750",
            state.databaseName
        )
    }

    @Test
    fun `PredavaciFormularTemplate parses vzhled, poleFormulare, and replaces email subject placeholders`() {
        val template = com.example.data.firebase.PredavaciFormularTemplate.fromMap(
            mapOf(
                "nazev" to "Protokol o předání čipu SA",
                "hlavickaOrganizace" to "Bytové družstvo Svornost",
                "textProhlaseni" to "Potvrzuji převzetí.",
                "predmetEmailu" to "Protokol {cp} / {prostor} - {uzivatel}",
                "kopieEmail" to "spravce@bds.cz",
                "poleFormulare" to listOf(
                    mapOf("key" to "uzivatel", "nazev" to "Nájemce", "poradi" to 1),
                    mapOf("key" to "prostor", "nazev" to "Jednotka", "poradi" to 2)
                ),
                "vzhled" to mapOf(
                    "logoBase64" to "data:image/png;base64,AAAA",
                    "logoSirkaPx" to 180L,
                    "zarovnaniLoga" to "center",
                    "primarniBarva" to "#123456",
                    "akcentBarva" to "abcdef"
                )
            )
        )

        assertEquals("Protokol o předání čipu SA", template.nazev)
        assertEquals("Bytové družstvo Svornost", template.hlavickaOrganizace)
        assertEquals("spravce@bds.cz", template.kopieEmail)
        assertEquals(true, template.vzhled.isLogoCentered)
        assertEquals(180, template.vzhled.logoSirkaPx)
        assertEquals("#123456", template.vzhled.primarniBarva)
        assertEquals("#ABCDEF", template.vzhled.akcentBarva)
        assertEquals("Nájemce", template.labelForField("uzivatel", "Fallback"))
        assertEquals(
            "Protokol 857 / Byt 21 - Jan Novák",
            template.formatEmailSubject(prostor = "Byt 21", uzivatel = "Jan Novák", cp = "857")
        )
    }

    @Test
    fun `PredavaciProtokolRecord serializes exact Firestore fields and builds HTML preview`() {
        val record = com.example.data.firebase.PredavaciProtokolRecord(
            nazevProtokolu = "Protokol o předání přístupového čipu",
            bytId = "857-BYT-21",
            cp = "857",
            prostor = "Byt 21",
            uzivatel = "Jan Novák",
            emailPrijemce = "jan@novak.cz",
            predaneCipy = listOf("24853086", "24605998"),
            typUkonu = "predani",
            poznamka = "Předány 2 ks čipů",
            odeslanoZ = "BDS INFO čip"
        )

        val map = record.toFirestoreCreateMap()
        assertEquals("Protokol o předání přístupového čipu", map["nazevProtokolu"])
        assertEquals("857-BYT-21", map["bytId"])
        assertEquals(listOf("24853086", "24605998"), map["predaneCipy"])
        assertEquals("predani", map["typUkonu"])
        assertEquals("BDS INFO čip", map["odeslanoZ"])
        assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), map["datumOdeslani"])

        val template = com.example.data.firebase.PredavaciFormularTemplate(
            hlavickaOrganizace = "BD <Test>",
            vzhled = com.example.data.firebase.PredavaciFormularVzhled(
                logoBase64 = "data:image/png;base64,iVBORw0KGgo=",
                logoSirkaPx = 150,
                zarovnaniLoga = "center",
                primarniBarva = "#0F294A",
                akcentBarva = "#1D4ED8"
            )
        )
        val html = com.example.domain.HandoverProtocolFormatter.buildHtmlDocument(
            record = record,
            template = template,
            chipsById = emptyMap()
        )
        assert(html.contains("24853086"))
        assert(html.contains("24605998"))
        assert(html.contains("BD &lt;Test&gt;"))
        assert(html.contains("width:150px"))
        assert(html.contains("#0F294A"))
    }

    @Test
    fun `buildDeactivateChipUpdates sets aktivni false and puvodniOznaceni deaktivovan with updatedAt`() {
        val updates = com.example.data.firebase.buildDeactivateChipUpdates()
        assertEquals(false, updates["aktivni"])
        assertEquals("deaktivován", updates["puvodniOznaceni"])
        assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), updates["updatedAt"])
        assertEquals(false, updates.containsKey("bytId"))
        assertEquals(false, updates.containsKey("cp"))
    }

    @Test
    fun `buildActivateChipUpdates restores puvodniOznaceni from deaktivovan to apartment designation with updatedAt`() {
        val ob = ObyvatelDocument(
            bytId = "857-BYT-21",
            cp = "857",
            prostor = "Byt 21"
        )
        val restoredUpdates = com.example.data.firebase.buildActivateChipUpdates(
            currentDesignation = "deaktivován",
            obyvatel = ob,
            bytId = "857-BYT-21"
        )
        assertEquals(true, restoredUpdates["aktivni"])
        assertEquals("BYT 21", restoredUpdates["puvodniOznaceni"])
        assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), restoredUpdates["updatedAt"])

        val fallbackFromBytId = com.example.data.firebase.buildActivateChipUpdates(
            currentDesignation = "deaktivovan",
            obyvatel = null,
            bytId = "857-BYT-21"
        )
        assertEquals(true, fallbackFromBytId["aktivni"])
        assertEquals("BYT 21", fallbackFromBytId["puvodniOznaceni"])
        assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), fallbackFromBytId["updatedAt"])

        val customPreserved = com.example.data.firebase.buildActivateChipUpdates(
            currentDesignation = "ÚKLID",
            obyvatel = ob,
            bytId = "857-BYT-21"
        )
        assertEquals(true, customPreserved["aktivni"])
        assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), customPreserved["updatedAt"])
        assertEquals(false, customPreserved.containsKey("puvodniOznaceni"))
    }

    @Test
    fun `HandoverProtocolFormatter renders DEAKTIVOVÁN for inactive chips`() {
        val chip = CipDocument(
            kartaCislo = "24853086",
            bytId = "857-BYT-21",
            cp = "857",
            puvodniOznaceni = "deaktivován",
            aktivni = false
        )
        val record = com.example.data.firebase.PredavaciProtokolRecord(
            bytId = "857-BYT-21",
            cp = "857",
            prostor = "Byt 21",
            uzivatel = "Jan Novák",
            predaneCipy = listOf("24853086")
        )
        val html = com.example.domain.HandoverProtocolFormatter.buildHtmlDocument(
            record = record,
            template = com.example.data.firebase.PredavaciFormularTemplate(),
            chipsById = mapOf("24853086" to chip)
        )
        assert(html.contains("DEAKTIVOVÁN"))
        assert(html.contains("deaktivován"))
    }

    @Test
    fun `HandoverProtocolFormatter generates A4 print layout with repeating thead and non-splitting signatures`() {
        val chips = (1..9).map { idx ->
            "2485308$idx"
        }
        val chipsById = chips.associateWith { id ->
            CipDocument(
                kartaCislo = id,
                bytId = "857-BYT-21",
                cp = "857",
                puvodniOznaceni = "BYT 21",
                kategorie = "byt",
                aktivni = true
            )
        }
        val record = com.example.data.firebase.PredavaciProtokolRecord(
            nazevProtokolu = "Protokol o předání přístupového čipu",
            bytId = "857-BYT-21",
            cp = "857",
            prostor = "Byt 21",
            uzivatel = "Jan Novák",
            predaneCipy = chips
        )
        val template = com.example.data.firebase.PredavaciFormularTemplate(
            textProhlaseni = "Potvrzuji převzetí uvedených čipů.",
            vzhled = com.example.data.firebase.PredavaciFormularVzhled(
                logoBase64 = "data:image/png;base64,iVBORw0KGgo=",
                logoSirkaPx = 150
            )
        )

        val html = com.example.domain.HandoverProtocolFormatter.buildHtmlDocument(
            record = record,
            template = template,
            chipsById = chipsById
        )

        assert(html.contains("size: A4 portrait;"))
        assert(html.contains("margin: 12mm;"))
        assert(html.contains("counter(page)"))
        assert(html.contains("counter(pages)"))
        assert(html.contains("<table class=\"print-layout\">"))
        assert(html.contains("display: table-header-group;"))
        assert(html.contains("Vchod č.p. 857 • Byt 21 • Jan Novák"))
        assert(html.contains("declaration-signatures-block"))
        assert(html.contains("break-inside: avoid;"))
        assert(html.contains("page-break-inside: avoid;"))

        val blockStart = html.indexOf("<div class=\"declaration-signatures-block\">")
        val declIndex = html.indexOf("Potvrzuji převzetí uvedených čipů.")
        val sigIndex = html.indexOf("Předal / Správce")
        assert(blockStart in 0 until declIndex)
        assert(declIndex < sigIndex)
    }

    @Test
    fun `FirestoreOfflineSupport configures unlimited PersistentCacheSettings`() {
        val settings = com.example.data.firebase.FirestoreOfflineSupport.buildPersistentFirestoreSettings()
        val cacheSettings = settings.cacheSettings
        assert(cacheSettings is com.google.firebase.firestore.PersistentCacheSettings)
        val persistent = cacheSettings as com.google.firebase.firestore.PersistentCacheSettings
        assertEquals(
            com.google.firebase.firestore.FirebaseFirestoreSettings.CACHE_SIZE_UNLIMITED,
            persistent.sizeBytes
        )
    }

    @Test
    fun `PortalDatabaseUiState computes isOfflineMode and isOnlineAndSynced accurately`() {
        val onlineFresh = com.example.data.firebase.PortalDatabaseUiState(
            connectionStatus = com.example.data.firebase.PortalConnectionStatus.CONNECTED,
            isDeviceOffline = false,
            isFromCache = false,
            hasPendingWrites = false
        )
        assertEquals(false, onlineFresh.isOfflineMode)
        assertEquals(true, onlineFresh.isOnlineAndSynced)

        val offlineFromNetwork = onlineFresh.copy(isDeviceOffline = true)
        assertEquals(true, offlineFromNetwork.isOfflineMode)
        assertEquals(false, offlineFromNetwork.isOnlineAndSynced)

        val offlineFromCache = onlineFresh.copy(isFromCache = true)
        assertEquals(true, offlineFromCache.isOfflineMode)
        assertEquals(false, offlineFromCache.isOnlineAndSynced)

        val pendingSyncOnline = onlineFresh.copy(hasPendingWrites = true)
        assertEquals(false, pendingSyncOnline.isOfflineMode)
        assertEquals(false, pendingSyncOnline.isOnlineAndSynced)
    }

    @Test
    fun `resolveOptimisticWrite returns QUEUED_OFFLINE immediately when offline and COMMITTED when online`() =
        kotlinx.coroutines.test.runTest {
            var listenerAttached = false
            val offlineOutcome = com.example.data.firebase.FirestoreOfflineSupport.resolveOptimisticWrite(
                isOnline = false,
                attachFailureListener = { listenerAttached = true },
                awaitServerCommit = { error("Must not block waiting for server commit when offline") }
            )
            assertEquals(com.example.data.firebase.FirestoreWriteOutcome.QUEUED_OFFLINE, offlineOutcome)
            assertEquals(true, offlineOutcome.isQueuedOffline)
            assertEquals(true, listenerAttached)

            val onlineOutcome = com.example.data.firebase.FirestoreOfflineSupport.resolveOptimisticWrite(
                isOnline = true,
                awaitServerCommit = { /* immediate server ACK */ }
            )
            assertEquals(com.example.data.firebase.FirestoreWriteOutcome.COMMITTED, onlineOutcome)
            assertEquals(false, onlineOutcome.isQueuedOffline)

            var timeoutListenerAttached = false
            val stalledOutcome = com.example.data.firebase.FirestoreOfflineSupport.resolveOptimisticWrite(
                isOnline = true,
                attachFailureListener = { timeoutListenerAttached = true },
                awaitServerCommit = { kotlinx.coroutines.delay(500L) },
                serverAckTimeoutMs = 20L
            )
            assertEquals(com.example.data.firebase.FirestoreWriteOutcome.QUEUED_OFFLINE, stalledOutcome)
            assertEquals(true, timeoutListenerAttached)
        }

    @Test
    fun `HandoverProtocolFormatter escapes HTML and handles blank optional fields safely`() {
        val record = com.example.data.firebase.PredavaciProtokolRecord(
            nazevProtokolu = "<script>alert(1)</script>",
            bytId = "",
            cp = "",
            prostor = "",
            uzivatel = "Novák & Syn",
            emailPrijemce = "",
            predaneCipy = emptyList(),
            typUkonu = "vraceni",
            poznamka = "Poznámka <b>test</b>\nDruhý řádek",
            odeslanoZ = "BDS INFO čip"
        )
        val html = com.example.domain.HandoverProtocolFormatter.buildHtmlDocument(
            record = record,
            template = com.example.data.firebase.PredavaciFormularTemplate(),
            chipsById = emptyMap()
        )
        assert(!html.contains("<script>"))
        assert(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"))
        assert(html.contains("Novák &amp; Syn"))
        assert(html.contains("Vrácení čipu"))
        assert(html.contains("Poznámka &lt;b&gt;test&lt;/b&gt;<br/>Druhý řádek"))
        assert(html.contains("Nebyly vybrány žádné čipy"))
    }

    @Test
    fun `CipKategorie exposes all five BDS portal categories with exact Czech labels`() {
        assertEquals("Bytový", CipKategorie.BYT.labelCs)
        assertEquals("Nebytový", CipKategorie.NEBYT.labelCs)
        assertEquals("Servis / UNI", CipKategorie.SERVIS.labelCs)
        assertEquals("Rezerva", CipKategorie.REZERVA.labelCs)
        assertEquals("Ostatní", CipKategorie.OSTATNI.labelCs)

        assertEquals(CipKategorie.BYT, CipKategorie.fromRaw("byt"))
        assertEquals(CipKategorie.NEBYT, CipKategorie.fromRaw("NEBYT"))
        assertEquals(CipKategorie.SERVIS, CipKategorie.fromRaw("servis"))
        assertEquals(CipKategorie.REZERVA, CipKategorie.fromRaw("rezerva"))
        assertEquals(CipKategorie.OSTATNI, CipKategorie.fromRaw("ostatni"))
    }

    @Test
    fun `buildChangeChipCategoryUpdates builds exact fields for rezerva, servis, byt, nebyt, and ostatni`() {
        val baseCip = CipDocument(
            kartaCislo = "24853086",
            systemId = 42L,
            bytId = "857-BYT-21",
            cp = "857",
            puvodniOznaceni = "BYT 21",
            kategorie = CipKategorie.BYT.rawValue,
            aktivni = true
        )
        val serverTs = com.google.firebase.firestore.FieldValue.serverTimestamp()

        val rezerva = com.example.data.firebase.buildChangeChipCategoryUpdates(
            cip = baseCip,
            targetKategorie = CipKategorie.REZERVA
        )
        assertEquals("rezerva", rezerva["kategorie"])
        assertNull(rezerva["bytId"])
        assertEquals("857", rezerva["cp"])
        assertEquals(false, rezerva["aktivni"])
        assertEquals("42", rezerva["puvodniOznaceni"])
        assertEquals(serverTs, rezerva["updatedAt"])

        val rezervaNoSystemId = com.example.data.firebase.buildChangeChipCategoryUpdates(
            cip = baseCip.copy(systemId = 0L),
            targetKategorie = CipKategorie.REZERVA
        )
        assertEquals("", rezervaNoSystemId["puvodniOznaceni"])

        val servis = com.example.data.firebase.buildChangeChipCategoryUpdates(
            cip = baseCip,
            targetKategorie = CipKategorie.SERVIS,
            customDesignation = "  ÚKLID  "
        )
        assertEquals("servis", servis["kategorie"])
        assertNull(servis["bytId"])
        assertEquals("UNI", servis["cp"])
        assertEquals(true, servis["aktivni"])
        assertEquals("ÚKLID", servis["puvodniOznaceni"])
        assertEquals(serverTs, servis["updatedAt"])

        val resident = ObyvatelDocument(
            bytId = "856-NEBYT-2",
            cp = "856",
            prostor = "Nebyt 2",
            typProstoru = "nebyt"
        )
        val nebyt = com.example.data.firebase.buildChangeChipCategoryUpdates(
            cip = baseCip.copy(bytId = null, cp = "UNI", aktivni = false),
            targetKategorie = CipKategorie.NEBYT,
            selectedObyvatel = resident
        )
        assertEquals("nebyt", nebyt["kategorie"])
        assertEquals("856-NEBYT-2", nebyt["bytId"])
        assertEquals("856", nebyt["cp"])
        assertEquals(true, nebyt["aktivni"])
        assertEquals("NEBYT 2", nebyt["puvodniOznaceni"])
        assertEquals(serverTs, nebyt["updatedAt"])

        val ostatni = com.example.data.firebase.buildChangeChipCategoryUpdates(
            cip = baseCip,
            targetKategorie = CipKategorie.OSTATNI,
            customCp = "UNI",
            customDesignation = "KOČÁRKÁRNA",
            customAktivni = true
        )
        assertEquals("ostatni", ostatni["kategorie"])
        assertNull(ostatni["bytId"])
        assertEquals("UNI", ostatni["cp"])
        assertEquals(true, ostatni["aktivni"])
        assertEquals("KOČÁRKÁRNA", ostatni["puvodniOznaceni"])
        assertEquals(serverTs, ostatni["updatedAt"])
    }

    @Test
    fun `InfocipVerzeDocument parses Firestore fields, release notes, history, and formats Czech update dialog message`() {
        val ts = com.google.firebase.Timestamp(1767225600L, 0)
        val doc = com.example.data.firebase.InfocipVerzeDocument.fromMap(
            mapOf(
                "versionCode" to 25L,
                "versionName" to "1.0.25",
                "apkUrl" to "https://github.com/spoustaml/bds-infocip-dist/releases/latest/download/bds-infocip.apk",
                "popisZmen" to "Nový přehled změn při aktualizaci a historie verzí v Info aplikace.",
                "zmeny" to listOf(
                    "Přehled novinek v okně nabídky aktualizace",
                    "Kompletní historie aktualizací a vylepšení v Info aplikace"
                ),
                "historieVerzi" to listOf(
                    mapOf(
                        "versionCode" to 24L,
                        "versionName" to "1.0.24",
                        "datum" to "10.12.2026",
                        "popisZmen" to "Oprava automatické instalace APK na pozadí",
                        "zmeny" to listOf("Doplnění REQUEST_INSTALL_PACKAGES a kontroly hlavičky APK")
                    )
                ),
                "updatedAt" to ts
            )
        )
        assertEquals(25, doc.versionCode)
        assertEquals("1.0.25", doc.versionName)
        assertEquals(
            "https://github.com/spoustaml/bds-infocip-dist/releases/latest/download/bds-infocip.apk",
            doc.apkUrl
        )
        assertEquals(ts, doc.updatedAt)
        assertEquals(true, doc.isNewerThan(24))
        assertEquals(false, doc.isNewerThan(25))
        assertEquals(false, doc.isNewerThan(10500001))
        assertEquals(
            "Dostupná aktualizace aplikace",
            com.example.data.firebase.InfocipVerzeDocument.DIALOG_TITLE
        )
        assertEquals(
            "Je k dispozici nová verze BDS INFO čip (v1.0.25). Chcete ji nyní stáhnout a nainstalovat?",
            doc.formatUpdateDialogMessage()
        )
        assertEquals(
            "Nový přehled změn při aktualizaci a historie verzí v Info aplikace.",
            doc.resolvedReleaseNotesSummary
        )
        assertEquals(2, doc.resolvedReleaseHighlights.size)
        assertEquals("Přehled novinek v okně nabídky aktualizace", doc.resolvedReleaseHighlights[0])

        val mergedHistory = com.example.data.firebase.InfocipVerzeDocument.resolveMergedHistory(doc)
        assertEquals("1.0.25", mergedHistory.first().versionName)
        assertEquals("1.0.24", mergedHistory[1].versionName)
        assert(mergedHistory.any { it.versionName == "1.0.5" })
        assert(mergedHistory.any { it.versionName == "1.0.1" })
    }

    @Test
    fun `AppUpdateLauncher resolves updates cache file, validates APK ZIP magic header, and deletes stale cached APK files`() {
        val tempCacheDir = java.nio.file.Files.createTempDirectory("bds-cache-test").toFile()
        try {
            val resolvedFile = com.example.ui.components.AppUpdateLauncher.resolveUpdateApkFile(tempCacheDir)
            assertEquals("updates", resolvedFile.parentFile?.name)
            assertEquals("bds-infocip-update.apk", resolvedFile.name)

            val updatesDir = resolvedFile.parentFile!!
            updatesDir.mkdirs()
            val htmlErrorFile = java.io.File(updatesDir, "bds-infocip-update.apk").apply {
                writeText("<!DOCTYPE html><html><body>Not found</body></html>")
            }
            val validApkFile = java.io.File(updatesDir, "bds-infocip-valid.apk").apply {
                writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x08, 0x00))
            }
            assertEquals(false, com.example.ui.components.AppUpdateLauncher.isValidApkFile(htmlErrorFile))
            assertEquals(true, com.example.ui.components.AppUpdateLauncher.isValidApkFile(validApkFile))

            val deletedCount = com.example.ui.components.AppUpdateLauncher.cleanupCachedUpdatesInDir(tempCacheDir)
            assertEquals(2, deletedCount)
            assertEquals(false, htmlErrorFile.exists())
            assertEquals(false, validApkFile.exists())
        } finally {
            tempCacheDir.deleteRecursively()
        }
    }

    @Test
    fun `Unified BDS Portal handover protocol splits active and deactivated unit chips, formats placeholders, and deduplicates user names`() {
        assertEquals(
            "Jan Novák",
            com.example.data.firebase.PredavaciProtokolRecord.deduplicateUserName("Jan Novák · Jan Novák")
        )
        assertEquals(
            "Jan Novák, Marie Nováková",
            com.example.data.firebase.PredavaciProtokolRecord.deduplicateUserName("Jan Novák, Jan Novák, Marie Nováková")
        )

        val template = com.example.data.firebase.PredavaciFormularTemplate.fromMap(
            mapOf(
                "nazev" to "Protokol o předání přístupového čipu",
                "hlavickaOrganizace" to "SVJ čp. 854, 355 a 356 · Praha · IČO: 12345678",
                "textProhlaseni" to "Já {uzivatel} potvrzuji převzetí čipu k jednotce {prostor} v domě {dum}.",
                "predmetEmailu" to "Předávací protokol čipu - {prostor} ({uzivatel})",
                "kopieEmail" to "spravce@bds.cz",
                "poleFormulare" to listOf(
                    "typUkonu",
                    "dum",
                    "prostor",
                    "uzivatel",
                    "datumACas",
                    "dotceneCipy",
                    "aktivniCipy",
                    "deaktivovaneCipy",
                    "poznamka",
                    "podpisy"
                ),
                "vzhled" to mapOf(
                    "logoBase64" to "",
                    "logoSirkaPx" to 72,
                    "zarovnaniLoga" to "left",
                    "primarniBarva" to "#0F3D6E",
                    "akcentBarva" to "#93C5FD"
                )
            )
        )

        val formattedDeclaration = template.formatDeclarationText(
            prostor = "Byt 12 (854-B12)",
            dum = template.formatDumLabel("854"),
            uzivatel = "Jan Novák",
            cp = "854"
        )
        assertEquals(
            "Já Jan Novák potvrzuji převzetí čipu k jednotce Byt 12 (854-B12) v domě SVJ čp. 854, 355 a 356 · Praha · IČO: 12345678 · Čp. 854.",
            formattedDeclaration
        )

        val activeHandedOverChip = CipDocument(
            kartaCislo = "24853086",
            systemId = 101,
            bytId = "854-B12",
            cp = "854",
            puvodniOznaceni = "BYT 12 - HLAVNÍ",
            aktivni = true,
            platnostOd = "01.01.2025",
            platnostDo = "31.12.2030",
            poznamka = "Nový čip"
        )
        val activeOtherUnitChip = CipDocument(
            kartaCislo = "24853087",
            systemId = 102,
            bytId = "854-B12",
            cp = "854",
            puvodniOznaceni = "BYT 12 - MANŽELKA",
            aktivni = true
        )
        val deactivatedUnitChip = CipDocument(
            kartaCislo = "24605998",
            systemId = 88,
            bytId = "854-B12",
            cp = "854",
            puvodniOznaceni = "deaktivován",
            aktivni = false,
            poznamka = "Ztracen"
        )
        val unrelatedUnitChip = CipDocument(
            kartaCislo = "99999999",
            systemId = 200,
            bytId = "857-BYT-21",
            cp = "857",
            puvodniOznaceni = "BYT 21",
            aktivni = true
        )
        val allCipy = listOf(activeHandedOverChip, activeOtherUnitChip, deactivatedUnitChip, unrelatedUnitChip)
        val chipsById = allCipy.associateBy { it.kartaCislo }

        val record = com.example.data.firebase.PredavaciProtokolRecord(
            nazevProtokolu = template.nazev,
            bytId = "854-B12",
            cp = "854",
            prostor = "Byt 12",
            uzivatel = "Jan Novák · Jan Novák",
            emailPrijemce = "jan.novak@example.cz",
            predaneCipy = listOf("24853086"),
            typUkonu = "predani",
            poznamka = "Předáno osobně u vchodu."
        )

        val resolved = com.example.domain.HandoverProtocolFormatter.resolveUnitChips(
            record = record,
            chipsById = chipsById,
            allCipy = allCipy
        )
        assertEquals(3, resolved.allUnitChips.size)
        assertEquals(2, resolved.activeChips.size)
        assertEquals(1, resolved.deactivatedChips.size)

        val html = com.example.domain.HandoverProtocolFormatter.buildHtmlDocument(
            record = record,
            template = template,
            chipsById = chipsById,
            allCipy = allCipy
        )

        assert(html.contains("BDS PORTÁL · EVIDENCE PŘÍSTUPOVÝCH ČIPŮ"))
        assert(html.contains("Datum vystavení"))
        assert(html.contains("Předmět úkonu"))
        assert(html.contains("Dotčené čipy v tomto úkonu"))
        assert(html.contains("Předávaný: <strong class=\"mono\">24853086</strong>"))
        assert(html.contains("Celkem čipů jednotky"))
        assert(html.contains("(3 ks)"))
        assert(html.contains("(2 ks)"))
        assert(html.contains("(1 ks)"))
        assert(html.contains("Aktivní čipy jednotky (2 ks)"))
        assert(html.contains("Deaktivované čipy jednotky (1 ks)"))
        assert(html.contains("#101"))
        assert(html.contains("#102"))
        assert(html.contains("#88"))
        assert(html.contains("01.01.2025 – 31.12.2030"))
        assert(html.contains(formattedDeclaration))
        assert(html.contains("Podpis zástupce domu / správce"))
        assert(html.contains("Podpis vlastníka / uživatele bytu"))
    }

    @Test
    fun `buildVerifyChipRevisionUpdates and buildSetChipRevisionRequiredUpdates emit strictly allowed firestore rules keys`() {
        val serverTs = com.google.firebase.firestore.FieldValue.serverTimestamp()

        val verifyPayload = com.example.data.firebase.buildVerifyChipRevisionUpdates(
            performedBy = "  Jan Správce  ",
            note = "  Ověřeno NFC čtečkou  "
        )
        assertEquals(
            setOf(
                "revizeNutna",
                "posledniRevize",
                "reviziProvedl",
                "revizeZdroj",
                "revizePoznamka",
                "updatedAt"
            ),
            verifyPayload.keys
        )
        assertEquals(false, verifyPayload["revizeNutna"])
        assertEquals(serverTs, verifyPayload["posledniRevize"])
        assertEquals("Jan Správce", verifyPayload["reviziProvedl"])
        assertEquals("BDS INFO čip", verifyPayload["revizeZdroj"])
        assertEquals("Ověřeno NFC čtečkou", verifyPayload["revizePoznamka"])
        assertEquals(serverTs, verifyPayload["updatedAt"])
        assertEquals(false, verifyPayload.containsKey("kartaCislo"))

        // Blank performer falls back to "Správce" and oversized strings are clamped
        val clampedPayload = com.example.data.firebase.buildVerifyChipRevisionUpdates(
            performedBy = "   ",
            note = "a".repeat(700)
        )
        assertEquals("Správce", clampedPayload["reviziProvedl"])
        assertEquals(500, (clampedPayload["revizePoznamka"] as String).length)

        val requestPayload = com.example.data.firebase.buildSetChipRevisionRequiredUpdates(true)
        assertEquals(setOf("revizeNutna", "updatedAt"), requestPayload.keys)
        assertEquals(true, requestPayload["revizeNutna"])
        assertEquals(serverTs, requestPayload["updatedAt"])

        val cancelPayload = com.example.data.firebase.buildSetChipRevisionRequiredUpdates(false)
        assertEquals(setOf("revizeNutna", "updatedAt"), cancelPayload.keys)
        assertEquals(false, cancelPayload["revizeNutna"])
    }

    @Test
    fun `CipDocument parses revision fields and computes CipRevisionStatus accurately`() {
        val revTs = com.google.firebase.Timestamp(1767312000L, 0)
        val verifiedCip = CipDocument.fromMap(
            docId = "24853086",
            data = mapOf(
                "kartaCislo" to "24853086",
                "aktivni" to true,
                "revizeNutna" to false,
                "posledniRevize" to revTs,
                "reviziProvedl" to "admin@bds.cz",
                "revizeZdroj" to "BDS INFO čip",
                "revizePoznamka" to "Ověřeno u vchodu"
            )
        )
        assertEquals(com.example.data.firebase.CipRevisionStatus.VERIFIED, verifiedCip.revisionStatus)
        assertEquals(revTs, verifiedCip.posledniRevize)
        assertEquals("admin@bds.cz", verifiedCip.reviziProvedl)
        assertEquals("BDS INFO čip", verifiedCip.revizeZdroj)
        assertEquals("Ověřeno u vchodu", verifiedCip.revizePoznamka)

        val pendingCip = verifiedCip.copy(revizeNutna = true)
        assertEquals(com.example.data.firebase.CipRevisionStatus.PENDING_REVISION, pendingCip.revisionStatus)
        assertEquals("Čeká na revizi", pendingCip.revisionStatus.labelCs)

        val noRevisionCip = CipDocument(kartaCislo = "24853086", revizeNutna = false, posledniRevize = null)
        assertEquals(com.example.data.firebase.CipRevisionStatus.NO_REVISION, noRevisionCip.revisionStatus)
        assertEquals("Bez revize", noRevisionCip.revisionStatus.labelCs)
    }

    @Test
    fun `RevizeCipuCampaignDocument, PortalUserRoleInfo, and audit log builder parse BDS Portal schema`() {
        val startedTs = com.google.firebase.Timestamp(1767225600L, 0)
        val campaign = com.example.data.firebase.RevizeCipuCampaignDocument.fromMap(
            mapOf(
                "aktivni" to true,
                "nazev" to "Revize čipů 2026",
                "rozsah" to "Aktivní čipy · Č.p. 857",
                "zahajenoDne" to startedTs,
                "zahajil" to "Ing. Novák",
                "celkemKRevizi" to 120L,
                "poznamka" to "Kontrolujte fyzické číslo čipu."
            )
        )
        assertEquals(true, campaign.aktivni)
        assertEquals("Revize čipů 2026", campaign.resolvedTitle)
        assertEquals("Aktivní čipy · Č.p. 857", campaign.resolvedScope)
        assertEquals(120, campaign.celkemKRevizi)
        assertEquals("Kontrolujte fyzické číslo čipu.", campaign.poznamka)

        val adminRole = com.example.data.firebase.PortalUserRoleInfo.fromMap(mapOf("role" to "admin"))
        assertEquals(true, adminRole.isAdminOrManager)
        assertEquals(true, adminRole.canVerifyChipRevision)

        val managerRole = com.example.data.firebase.PortalUserRoleInfo.fromMap(mapOf("role" to "spravce"))
        assertEquals(true, managerRole.canVerifyChipRevision)

        val granularRole = com.example.data.firebase.PortalUserRoleInfo.fromMap(
            mapOf(
                "role" to "uzivatel",
                "prava" to mapOf("aktivace_cipu" to true)
            )
        )
        assertEquals(false, granularRole.isAdminOrManager)
        assertEquals(true, granularRole.canVerifyChipRevision)

        val viewerRole = com.example.data.firebase.PortalUserRoleInfo.fromMap(mapOf("role" to "ctenar"))
        assertEquals(false, viewerRole.canVerifyChipRevision)

        val cip = CipDocument(kartaCislo = "24853086", bytId = "857-BYT-21", aktivni = true)
        val audit = com.example.data.firebase.buildChipRevisionAuditLogMap(
            cip = cip,
            performedBy = "Správce",
            performedByEmail = "spravce@bds.cz",
            note = "Ověřeno NFC"
        )
        assertEquals("Revize čipu – ověřeno", audit["action"])
        assertEquals("24853086 (857-BYT-21) · BDS INFO čip", audit["target"])
        assertEquals("Správce", audit["user"])
        assertEquals("spravce@bds.cz", audit["userEmail"])
        assertEquals("Ověřeno NFC", audit["details"])
        assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), audit["timestamp"])
    }
}



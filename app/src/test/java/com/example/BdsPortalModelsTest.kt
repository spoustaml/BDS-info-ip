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
    fun `buildDeactivateChipUpdates sets aktivni false, empty doors, puvodniOznaceni deaktivovan, and local platnostOd with updatedAt`() {
        val updates = com.example.data.firebase.buildDeactivateChipUpdates(todayIso = "2026-12-20")
        assertEquals(false, updates["aktivni"])
        assertEquals(emptyList<String>(), updates["povoleneDvere"])
        assertEquals("deaktivován", updates["puvodniOznaceni"])
        assertEquals("2026-12-20", updates["platnostOd"])
        assertEquals("dirty", updates["sync_status"])
        assertEquals("", updates["sync_error"])
        assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), updates["updatedAt"])
        assertEquals(false, updates.containsKey("bytId"))
        assertEquals(false, updates.containsKey("cp"))
        assertEquals(false, updates.containsKey("platnostDo"))
        assertEquals(false, updates.containsKey("last_synced_at"))
    }

    @Test
    fun `buildActivateChipUpdates restores puvodniOznaceni to UNIT - CP and validates non-empty doors`() {
        val ob = ObyvatelDocument(
            bytId = "857-BYT-21",
            cp = "857",
            prostor = "Byt 21"
        )
        val restoredUpdates = com.example.data.firebase.buildActivateChipUpdates(
            currentDesignation = "deaktivován",
            obyvatel = ob,
            bytId = "857-BYT-21",
            cp = "857",
            selectedDoorIds = listOf("857-hlavni"),
            todayIso = "2026-12-20"
        )
        assertEquals(true, restoredUpdates["aktivni"])
        assertEquals("BYT 21 - 857", restoredUpdates["puvodniOznaceni"])
        assertEquals(listOf("857-hlavni"), restoredUpdates["povoleneDvere"])
        assertEquals("2026-12-20", restoredUpdates["platnostOd"])
        assertEquals("dirty", restoredUpdates["sync_status"])
        assertEquals("", restoredUpdates["sync_error"])
        assertEquals(false, restoredUpdates.containsKey("platnostDo"))
        assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), restoredUpdates["updatedAt"])

        val fallbackFromBytId = com.example.data.firebase.buildActivateChipUpdates(
            currentDesignation = "deaktivovan",
            obyvatel = null,
            bytId = "857-BYT-21",
            cp = "857",
            todayIso = "2026-12-20"
        )
        assertEquals(true, fallbackFromBytId["aktivni"])
        assertEquals("BYT 21 - 857", fallbackFromBytId["puvodniOznaceni"])
        assertEquals("2026-12-20", fallbackFromBytId["platnostOd"])
        assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), fallbackFromBytId["updatedAt"])

        val unassignedCustom = com.example.data.firebase.buildActivateChipUpdates(
            currentDesignation = "ÚKLID",
            obyvatel = null,
            bytId = null,
            cp = "UNI",
            systemId = 520L,
            todayIso = "2026-12-20"
        )
        assertEquals(true, unassignedCustom["aktivni"])
        assertEquals("ÚKLID", unassignedCustom["puvodniOznaceni"])
        assertEquals(com.google.firebase.firestore.FieldValue.serverTimestamp(), unassignedCustom["updatedAt"])

        var threwOnEmptyDoors = false
        try {
            com.example.data.firebase.buildActivateChipUpdates(
                currentDesignation = "deaktivován",
                obyvatel = ob,
                bytId = "857-BYT-21",
                cp = "857",
                selectedDoorIds = emptyList()
            )
        } catch (_: IllegalArgumentException) {
            threwOnEmptyDoors = true
        }
        assertEquals(true, threwOnEmptyDoors)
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
            targetKategorie = CipKategorie.REZERVA,
            todayIso = "2026-12-20"
        )
        assertEquals("rezerva", rezerva["kategorie"])
        assertNull(rezerva["bytId"])
        assertEquals("857", rezerva["cp"])
        assertEquals(false, rezerva["aktivni"])
        assertEquals(emptyList<String>(), rezerva["povoleneDvere"])
        assertEquals("deaktivován", rezerva["puvodniOznaceni"])
        assertEquals("2026-12-20", rezerva["platnostOd"])
        assertEquals(false, rezerva.containsKey("platnostDo"))
        assertEquals(serverTs, rezerva["updatedAt"])

        val rezervaNoSystemId = com.example.data.firebase.buildChangeChipCategoryUpdates(
            cip = baseCip.copy(systemId = 0L),
            targetKategorie = CipKategorie.REZERVA,
            todayIso = "2026-12-20"
        )
        assertEquals("deaktivován", rezervaNoSystemId["puvodniOznaceni"])
        assertEquals(emptyList<String>(), rezervaNoSystemId["povoleneDvere"])

        val servis = com.example.data.firebase.buildChangeChipCategoryUpdates(
            cip = baseCip,
            targetKategorie = CipKategorie.SERVIS,
            customDesignation = "  ÚKLID  ",
            defaultDoorIds = listOf("854-hlavni", "855-hlavni"),
            todayIso = "2026-12-20"
        )
        assertEquals("servis", servis["kategorie"])
        assertNull(servis["bytId"])
        assertEquals("UNI", servis["cp"])
        assertEquals(true, servis["aktivni"])
        assertEquals("ÚKLID", servis["puvodniOznaceni"])
        assertEquals(listOf("854-hlavni", "855-hlavni"), servis["povoleneDvere"])
        assertEquals("2026-12-20", servis["platnostOd"])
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
            selectedObyvatel = resident,
            defaultDoorIds = listOf("856-hlavni", "856-zadni"),
            todayIso = "2026-12-20"
        )
        assertEquals("nebyt", nebyt["kategorie"])
        assertEquals("856-NEBYT-2", nebyt["bytId"])
        assertEquals("856", nebyt["cp"])
        assertEquals(true, nebyt["aktivni"])
        assertEquals("NEBYT 2 - 856", nebyt["puvodniOznaceni"])
        assertEquals(listOf("856-hlavni", "856-zadni"), nebyt["povoleneDvere"])
        assertEquals("2026-12-20", nebyt["platnostOd"])
        assertEquals(serverTs, nebyt["updatedAt"])

        val ostatni = com.example.data.firebase.buildChangeChipCategoryUpdates(
            cip = baseCip,
            targetKategorie = CipKategorie.OSTATNI,
            customCp = "UNI",
            customDesignation = "KOČÁRKÁRNA",
            customAktivni = true,
            defaultDoorIds = listOf("854-hlavni"),
            todayIso = "2026-12-20"
        )
        assertEquals("ostatni", ostatni["kategorie"])
        assertNull(ostatni["bytId"])
        assertEquals("UNI", ostatni["cp"])
        assertEquals(true, ostatni["aktivni"])
        assertEquals("KOČÁRKÁRNA", ostatni["puvodniOznaceni"])
        assertEquals("2026-12-20", ostatni["platnostOd"])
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
    fun `InfocipVerzeDocument filters out short English commit messages and shows detailed Czech history`() {
        assertEquals(true, com.example.data.firebase.InfocipVerzeDocument.isLikelyEnglishOrTooShort("feat: add chip status badge"))
        assertEquals(true, com.example.data.firebase.InfocipVerzeDocument.isLikelyEnglishOrTooShort("Sync changes from AI Studio"))
        assertEquals(true, com.example.data.firebase.InfocipVerzeDocument.isLikelyEnglishOrTooShort("Update app"))
        assertEquals(true, com.example.data.firebase.InfocipVerzeDocument.isLikelyEnglishOrTooShort("Krátká zpráva"))
        assertEquals(
            false,
            com.example.data.firebase.InfocipVerzeDocument.isLikelyEnglishOrTooShort(
                "Zobrazení stavu ověření čipů přímo v detailu bytu a sjednocení pravidel s BDS Portálem."
            )
        )

        val remoteWithEnglish = com.example.data.firebase.InfocipVerzeDocument.fromMap(
            mapOf(
                "versionCode" to 12L,
                "versionName" to "1.0.12",
                "popisZmen" to "feat: show verification badge in apartment detail",
                "zmeny" to listOf("feat: show verification badge in apartment detail"),
                "historieVerzi" to listOf(
                    mapOf(
                        "versionCode" to 8L,
                        "versionName" to "1.0.8",
                        "datum" to "18.12.2026",
                        "popisZmen" to "Sync changes from AI Studio",
                        "zmeny" to listOf("Sync changes from AI Studio")
                    )
                )
            )
        )

        assertEquals(
            com.example.data.firebase.InfocipVerzeDocument.DEFAULT_UPDATE_SUMMARY,
            remoteWithEnglish.resolvedReleaseNotesSummary
        )
        assertEquals(
            com.example.data.firebase.InfocipVerzeDocument.DEFAULT_UPDATE_HIGHLIGHTS,
            remoteWithEnglish.resolvedReleaseHighlights
        )

        val merged = com.example.data.firebase.InfocipVerzeDocument.resolveMergedHistory(remoteWithEnglish)
        val v8 = merged.first { it.versionName == "1.0.8" }
        assert(v8.summary.contains("Automatické sestavení verze v1.0.8"))
        assert(v8.highlights.isNotEmpty())
        assertEquals(false, v8.summary.contains("AI Studio"))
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

    @Test
    fun `PristupoveDvereConfig defaultConfig provides 5 controllers and 10 doors and parses dynamic Firestore maps`() {
        val defaults = com.example.data.firebase.PristupoveDvereConfig.defaultConfig()
        assertEquals(false, defaults.isLoadedFromFirestore)
        assertEquals(5, defaults.kontrolery.size)
        assertEquals(10, defaults.dvere.size)
        assertEquals("ctrl-854", defaults.kontrolery.first().id)
        assertEquals("854-hlavni", defaults.dvere.first().id)
        assertEquals("854-H", defaults.dvere.first().zkratka)
        assertEquals("858-zadni", defaults.dvere.last().id)
        assertEquals("858-Z", defaults.dvere.last().zkratka)

        // Empty map falls back cleanly to defaults
        val fallback = com.example.data.firebase.PristupoveDvereConfig.fromMap(emptyMap())
        assertEquals(5, fallback.kontrolery.size)
        assertEquals(10, fallback.dvere.size)
        assertEquals(false, fallback.isLoadedFromFirestore)

        // Dynamic config with extra shared controller and door
        val dynamic = com.example.data.firebase.PristupoveDvereConfig.fromMap(
            mapOf(
                "kontrolery" to listOf(
                    mapOf("id" to "ctrl-854", "nazev" to "Kontrolér č.p. 854", "cp" to "854", "poznamka" to "Rozvaděč"),
                    mapOf("id" to "ctrl-spol", "nazev" to "Společný kontrolér", "cp" to "SPOLECNE")
                ),
                "dvere" to listOf(
                    mapOf("id" to "854-hlavni", "kontrolerId" to "ctrl-854", "cp" to "854", "nazev" to "Hlavní 854", "zkratka" to "854-H", "poradi" to 1, "aktivni" to true),
                    mapOf("id" to "garaz", "kontrolerId" to "ctrl-spol", "cp" to "SPOLECNE", "nazev" to "Garáž", "zkratka" to "GAR", "poradi" to 2, "aktivni" to true),
                    mapOf("id" to "stary", "kontrolerId" to "ctrl-neznamy", "cp" to "999", "nazev" to "Staré dveře", "zkratka" to "OLD", "poradi" to 3, "aktivni" to false)
                )
            )
        )
        assertEquals(true, dynamic.isLoadedFromFirestore)
        assertEquals(2, dynamic.kontrolery.size)
        assertEquals(3, dynamic.dvere.size)
        assertEquals("Rozvaděč", dynamic.kontrolery.first().poznamka)
        val grouped = dynamic.groupedDoorsByController()
        assertEquals(3, grouped.size) // includes fallback group for orphan door
        assertEquals("Ostatní dveře", grouped.last().first.nazev)
    }

    @Test
    fun `CipDocument distinguishes null povoleneDvere from explicit empty list and resolves access rules`() {
        val config = com.example.data.firebase.PristupoveDvereConfig.defaultConfig()

        val absentCip = CipDocument.fromMap(
            docId = "100",
            data = mapOf("kartaCislo" to "100", "cp" to "854", "kategorie" to "byt", "aktivni" to true)
        )
        assertNull(absentCip.povoleneDvere)
        val absentSummary = config.resolveChipDoorAccess(absentCip)
        assertEquals(true, absentSummary.isDefaultDerived)
        assertEquals(listOf("854-hlavni", "854-zadni"), absentSummary.effectiveDoorIds)
        assertEquals("854-H, 854-Z", absentSummary.compactLabel)
        assertEquals(false, absentSummary.hasExtendedAccess)

        val emptyCip = CipDocument.fromMap(
            docId = "101",
            data = mapOf(
                "kartaCislo" to "101",
                "cp" to "854",
                "kategorie" to "byt",
                "povoleneDvere" to emptyList<String>()
            )
        )
        assertEquals(emptyList<String>(), emptyCip.povoleneDvere)
        val emptySummary = config.resolveChipDoorAccess(emptyCip)
        assertEquals(false, emptySummary.isDefaultDerived)
        assertEquals(emptyList<String>(), emptySummary.effectiveDoorIds)
        assertEquals("Žádné dveře", emptySummary.compactLabel)
        assertEquals(false, emptySummary.hasExtendedAccess)

        val servisCip = CipDocument.fromMap(
            docId = "102",
            data = mapOf("kartaCislo" to "102", "cp" to "UNI", "kategorie" to "servis", "aktivni" to true)
        )
        val servisSummary = config.resolveChipDoorAccess(servisCip)
        assertEquals(true, servisSummary.isDefaultDerived)
        assertEquals(true, servisSummary.opensAllActiveDoors)
        assertEquals("Všechny dveře", servisSummary.compactLabel)
        assertEquals(false, servisSummary.hasExtendedAccess)

        val extendedCip = CipDocument.fromMap(
            docId = "103",
            data = mapOf(
                "kartaCislo" to "103",
                "cp" to "854",
                "kategorie" to "byt",
                "povoleneDvere" to listOf("854-hlavni", "856-zadni", "854-hlavni")
            )
        )
        val extSummary = config.resolveChipDoorAccess(extendedCip)
        assertEquals(false, extSummary.isDefaultDerived)
        assertEquals(listOf("854-hlavni", "856-zadni"), extSummary.effectiveDoorIds)
        assertEquals(true, extSummary.hasExtendedAccess)
        assertEquals(listOf("856"), extSummary.extraCps)
        assertEquals("+ č.p. 856", extSummary.extendedBadgeLabel)
    }

    @Test
    fun `buildUpdateChipAllowedDoorsUpdates, audit log builder, and string write permissions match BDS Portal rules`() {
        val serverTs = com.google.firebase.firestore.FieldValue.serverTimestamp()
        val oversized = (1..60).map { "door-$it" } + listOf("door-1", "   ")
        val updates = com.example.data.firebase.buildUpdateChipAllowedDoorsUpdates(
            selectedDoorIds = oversized,
            todayIso = "2026-12-20"
        )
        assertEquals(setOf("povoleneDvere", "platnostOd", "sync_status", "sync_error", "updatedAt"), updates.keys)
        assertEquals("2026-12-20", updates["platnostOd"])
        assertEquals("dirty", updates["sync_status"])
        assertEquals("", updates["sync_error"])
        assertEquals(false, updates.containsKey("last_synced_at"))
        assertEquals(false, updates.containsKey("platnostDo"))
        assertEquals(serverTs, updates["updatedAt"])
        @Suppress("UNCHECKED_CAST")
        val savedDoors = updates["povoleneDvere"] as List<String>
        assertEquals(50, savedDoors.size)
        assertEquals("door-1", savedDoors.first())
        assertEquals("door-50", savedDoors.last())

        val config = com.example.data.firebase.PristupoveDvereConfig.defaultConfig()
        val cip = CipDocument(kartaCislo = "24853086", cp = "854", bytId = "854-BYT-1")
        val audit = com.example.data.firebase.buildDoorAccessAuditLogMap(
            cip = cip,
            selectedDoorIds = listOf("854-hlavni", "856-zadni"),
            config = config,
            performedBy = "Správce",
            performedByEmail = "spravce@bds.cz"
        )
        assertEquals("Změna přístupů ke dveřím čipu", audit["action"])
        assertEquals("24853086", audit["target"])
        assertEquals("Správce", audit["user"])
        assertEquals("spravce@bds.cz", audit["userEmail"])
        assertEquals(serverTs, audit["timestamp"])
        val details = audit["details"] as String
        assert(details.contains("24853086"))
        assert(details.contains("854"))
        assert(details.contains("854-H"))
        assert(details.contains("856-Z"))

        val spravceWriteRole = com.example.data.firebase.PortalUserRoleInfo.fromMap(
            mapOf(
                "role" to "spravce",
                "prava" to mapOf("kategorie_cipu" to "write")
            )
        )
        assertEquals(true, spravceWriteRole.canChangeCategory)
        assertEquals(true, spravceWriteRole.canManageDoorAccess)

        val spravceReadOnlyRole = com.example.data.firebase.PortalUserRoleInfo.fromMap(
            mapOf(
                "role" to "spravce",
                "prava" to mapOf("kategorie_cipu" to "read", "aktivace_cipu" to "none")
            )
        )
        assertEquals(false, spravceReadOnlyRole.canChangeCategory)
        assertEquals(false, spravceReadOnlyRole.canActivateChip)
        assertEquals(false, spravceReadOnlyRole.canManageDoorAccess)

        val adminOnlyRole = com.example.data.firebase.PortalUserRoleInfo.fromMap(
            mapOf("role" to "admin")
        )
        assertEquals(true, adminOnlyRole.canManageDoorAccess)
    }

    @Test
    fun `ChipSyncStatus parses missing, valid, and unknown values and CipDocument reads last_synced_at and sync_error`() {
        assertEquals(com.example.data.firebase.ChipSyncStatus.SYNCED, com.example.data.firebase.ChipSyncStatus.fromRaw(null))
        assertEquals(com.example.data.firebase.ChipSyncStatus.SYNCED, com.example.data.firebase.ChipSyncStatus.fromRaw(""))
        assertEquals(com.example.data.firebase.ChipSyncStatus.SYNCED, com.example.data.firebase.ChipSyncStatus.fromRaw("synced"))
        assertEquals(com.example.data.firebase.ChipSyncStatus.DIRTY, com.example.data.firebase.ChipSyncStatus.fromRaw("dirty"))
        assertEquals(com.example.data.firebase.ChipSyncStatus.PENDING, com.example.data.firebase.ChipSyncStatus.fromRaw("pending"))
        assertEquals(com.example.data.firebase.ChipSyncStatus.ERROR, com.example.data.firebase.ChipSyncStatus.fromRaw("error"))
        assertEquals(com.example.data.firebase.ChipSyncStatus.SYNCED, com.example.data.firebase.ChipSyncStatus.fromRaw("unknown"))

        val syncTs = com.google.firebase.Timestamp(1767225600L, 0)
        val cipWithTs = CipDocument.fromMap(
            docId = "24853086",
            data = mapOf(
                "kartaCislo" to "24853086",
                "sync_status" to "error",
                "last_synced_at" to syncTs,
                "sync_error" to "X".repeat(1200)
            )
        )
        assertEquals(com.example.data.firebase.ChipSyncStatus.ERROR, cipWithTs.resolvedSyncStatus)
        assertEquals(syncTs, cipWithTs.lastSyncedAt)
        assert(cipWithTs.formattedLastSyncedAt.isNotBlank())
        assertEquals(1000, cipWithTs.cleanSyncError.length)

        val cipWithIso = CipDocument.fromMap(
            docId = "24853087",
            data = mapOf(
                "kartaCislo" to "24853087",
                "sync_status" to "pending",
                "last_synced_at" to "2026-12-19T14:30:00Z"
            )
        )
        assertEquals(com.example.data.firebase.ChipSyncStatus.PENDING, cipWithIso.resolvedSyncStatus)
        assertNull(cipWithIso.lastSyncedAt)
        assertEquals("2026-12-19T14:30:00Z", cipWithIso.formattedLastSyncedAt)

        val cipMissingSync = CipDocument.fromMap(
            docId = "24853088",
            data = mapOf("kartaCislo" to "24853088")
        )
        assertNull(cipMissingSync.syncStatus)
        assertEquals(com.example.data.firebase.ChipSyncStatus.SYNCED, cipMissingSync.resolvedSyncStatus)
        assertEquals("", cipMissingSync.formattedLastSyncedAt)
    }

    @Test
    fun `access-changing updates set sync_status dirty and clear sync_error without touching last_synced_at or revision updates`() {
        val cip = CipDocument(
            kartaCislo = "24853086",
            systemId = 10L,
            bytId = "854-BYT-1",
            cp = "854",
            puvodniOznaceni = "BYT 1",
            kategorie = "byt",
            aktivni = true
        )

        // New / merged chip with markDirty = true includes required fields + dirty, never last_synced_at
        val fullDirty = cip.toFullMap(markDirty = true)
        assertEquals("dirty", fullDirty["sync_status"])
        assertEquals("", fullDirty["sync_error"])
        assertEquals(false, fullDirty.containsKey("last_synced_at"))

        // Deactivate, activate, category change, and door access all mark dirty + clear sync_error
        val deactivate = com.example.data.firebase.buildDeactivateChipUpdates()
        assertEquals("dirty", deactivate["sync_status"])
        assertEquals("", deactivate["sync_error"])
        assertEquals(false, deactivate.containsKey("last_synced_at"))

        val activate = com.example.data.firebase.buildActivateChipUpdates("deaktivován", null, "854-BYT-1")
        assertEquals("dirty", activate["sync_status"])
        assertEquals("", activate["sync_error"])
        assertEquals(false, activate.containsKey("last_synced_at"))

        val category = com.example.data.firebase.buildChangeChipCategoryUpdates(cip, CipKategorie.REZERVA)
        assertEquals("dirty", category["sync_status"])
        assertEquals("", category["sync_error"])
        assertEquals(false, category.containsKey("last_synced_at"))

        val doors = com.example.data.firebase.buildUpdateChipAllowedDoorsUpdates(listOf("854-hlavni"))
        assertEquals("dirty", doors["sync_status"])
        assertEquals("", doors["sync_error"])
        assertEquals(false, doors.containsKey("last_synced_at"))

        // Pure revision operations MUST NOT touch sync_status, sync_error, last_synced_at, or platnostOd
        val verifyRev = com.example.data.firebase.buildVerifyChipRevisionUpdates("Správce", "OK")
        assertEquals(false, verifyRev.containsKey("sync_status"))
        assertEquals(false, verifyRev.containsKey("sync_error"))
        assertEquals(false, verifyRev.containsKey("last_synced_at"))
        assertEquals(false, verifyRev.containsKey("platnostOd"))

        val toggleRev = com.example.data.firebase.buildSetChipRevisionRequiredUpdates(true)
        assertEquals(false, toggleRev.containsKey("sync_status"))
        assertEquals(false, toggleRev.containsKey("sync_error"))
        assertEquals(false, toggleRev.containsKey("last_synced_at"))
        assertEquals(false, toggleRev.containsKey("platnostOd"))

        // Generic partial update helper marks dirty when access-affecting fields (including puvodniOznaceni) change
        assertEquals(true, com.example.data.firebase.requiresControllerSyncDirty(listOf("bytId")))
        assertEquals(true, com.example.data.firebase.requiresControllerSyncDirty(listOf("platnostDo")))
        assertEquals(true, com.example.data.firebase.requiresControllerSyncDirty(listOf("puvodniOznaceni")))
        assertEquals(false, com.example.data.firebase.requiresControllerSyncDirty(listOf("poznamka", "revizeNutna")))

        val noteOnly = com.example.data.firebase.withControllerSyncDirtyIfNeeded(mapOf("poznamka" to "Pozn."))
        assertEquals(false, noteOnly.containsKey("sync_status"))

        val validityEdit = com.example.data.firebase.withControllerSyncDirtyIfNeeded(
            mapOf("platnostDo" to "2027-12-31", "last_synced_at" to "should-be-removed")
        )
        assertEquals("dirty", validityEdit["sync_status"])
        assertEquals("", validityEdit["sync_error"])
        assertEquals(false, validityEdit.containsKey("last_synced_at"))
    }

    @Test
    fun `formatChipDesignation enforces exact BDS Portal rules for active, deactivated, assigned, and unassigned chips`() {
        val ob1 = ObyvatelDocument(bytId = "854-BYT-1", cp = "854", prostor = "Byt 1")
        assertEquals(
            "deaktivován",
            com.example.data.firebase.formatChipDesignation(
                aktivni = false,
                bytId = "854-BYT-1",
                cp = "854",
                systemId = 520L,
                obyvatel = ob1,
                rawLabel = "BYT 1 - 854"
            )
        )
        assertEquals(
            "BYT 1 - 854",
            com.example.data.firebase.formatChipDesignation(
                aktivni = true,
                bytId = "854-BYT-1",
                cp = "854",
                obyvatel = ob1
            )
        )
        // Does not duplicate trailing - <cp>
        assertEquals(
            "BYT 1 - 854",
            com.example.data.firebase.formatChipDesignation(
                aktivni = true,
                bytId = "854-BYT-1",
                cp = "854",
                obyvatel = null,
                rawLabel = "BYT 1 - 854"
            )
        )
        // Never appends UNI or empty cp
        assertEquals(
            "BYT 1",
            com.example.data.firebase.formatChipDesignation(
                aktivni = true,
                bytId = "UNI-BYT-1",
                cp = "UNI",
                obyvatel = null,
                rawLabel = "Byt 1"
            )
        )
        assertEquals(
            "BYT 1",
            com.example.data.firebase.formatChipDesignation(
                aktivni = true,
                bytId = "854-BYT-1",
                cp = "",
                obyvatel = null,
                rawLabel = "Byt 1"
            )
        )
        // Active unassigned preserves custom text or falls back to systemId
        assertEquals(
            "SERVIS",
            com.example.data.firebase.formatChipDesignation(
                aktivni = true,
                bytId = null,
                cp = "UNI",
                systemId = 520L,
                rawLabel = "SERVIS"
            )
        )
        assertEquals(
            "520",
            com.example.data.firebase.formatChipDesignation(
                aktivni = true,
                bytId = null,
                cp = "854",
                systemId = 520L,
                rawLabel = "deaktivován"
            )
        )
    }

    @Test
    fun `localTodayIsoDate formats local timezone date instead of UTC`() {
        val instant = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.parse("2026-12-19T23:30:00Z")!!

        assertEquals(
            "2026-12-19",
            com.example.data.firebase.localTodayIsoDate(instant, java.util.TimeZone.getTimeZone("UTC"))
        )
        assertEquals(
            "2026-12-20",
            com.example.data.firebase.localTodayIsoDate(instant, java.util.TimeZone.getTimeZone("Europe/Prague"))
        )
    }

    @Test
    fun `saving zero doors auto-deactivates chip and activation with zero doors throws while deactivated null doors resolve empty`() {
        val autoDeact = com.example.data.firebase.buildUpdateChipAllowedDoorsUpdates(
            selectedDoorIds = emptyList(),
            activateChip = false,
            todayIso = "2026-12-20"
        )
        assertEquals(emptyList<String>(), autoDeact["povoleneDvere"])
        assertEquals(false, autoDeact["aktivni"])
        assertEquals("deaktivován", autoDeact["puvodniOznaceni"])
        assertEquals("2026-12-20", autoDeact["platnostOd"])
        assertEquals("dirty", autoDeact["sync_status"])
        assertEquals("", autoDeact["sync_error"])
        assertEquals(false, autoDeact.containsKey("bytId"))
        assertEquals(false, autoDeact.containsKey("cp"))
        assertEquals(false, autoDeact.containsKey("platnostDo"))

        var threw = false
        try {
            com.example.data.firebase.buildUpdateChipAllowedDoorsUpdates(
                selectedDoorIds = emptyList(),
                cip = CipDocument(kartaCislo = "24853086", cp = "854", bytId = "854-BYT-1"),
                activateChip = true
            )
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertEquals(true, threw)

        val config = com.example.data.firebase.PristupoveDvereConfig.defaultConfig()
        val deactivatedNullDoors = CipDocument(
            kartaCislo = "200",
            cp = "854",
            kategorie = "byt",
            aktivni = false,
            povoleneDvere = null
        )
        val summary = config.resolveChipDoorAccess(deactivatedNullDoors)
        assertEquals(emptyList<String>(), summary.effectiveDoorIds)
        assertEquals(false, summary.isDefaultDerived)

        // Activating via door dialog writes povoleneDvere, aktivni = true, formatted puvodniOznaceni, platnostOd, dirty
        val ob = ObyvatelDocument(bytId = "854-BYT-1", cp = "854", prostor = "Byt 1")
        val activateWithDoors = com.example.data.firebase.buildUpdateChipAllowedDoorsUpdates(
            selectedDoorIds = listOf("854-hlavni", "854-zadni"),
            cip = deactivatedNullDoors.copy(bytId = "854-BYT-1"),
            obyvatel = ob,
            activateChip = true,
            todayIso = "2026-12-20"
        )
        assertEquals(listOf("854-hlavni", "854-zadni"), activateWithDoors["povoleneDvere"])
        assertEquals(true, activateWithDoors["aktivni"])
        assertEquals("BYT 1 - 854", activateWithDoors["puvodniOznaceni"])
        assertEquals("2026-12-20", activateWithDoors["platnostOd"])
        assertEquals("dirty", activateWithDoors["sync_status"])
        assertEquals("", activateWithDoors["sync_error"])
    }
}

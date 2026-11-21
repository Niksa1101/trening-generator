package dev.trening.app.feature.podesavanja

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import dev.trening.app.feature.podesavanja.export.ExportJsonUseCase
import dev.trening.app.feature.podesavanja.export.JsonExportDestination
import dev.trening.app.feature.podesavanja.export.JsonExportFailure
import dev.trening.app.feature.podesavanja.export.JsonExportSnapshot
import dev.trening.app.feature.podesavanja.export.JsonExportSource
import dev.trening.data.backup.BackupTableOrder
import dev.trening.designsystem.theme.TgTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * Tok JSON izvoza (T056): upozorenje da fajl nije šifrovan, jedna potvrda, pa picker; sadržaj se čita i upisuje
 * tek kad korisnik izabere fajl.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class JsonExportFlowTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var fixture: PodesavanjaFixture
    private var reads = 0
    private var lockedSource = false
    private val opened = mutableListOf<Uri>()
    private val discarded = mutableListOf<Uri>()
    private val output = ByteArrayOutputStream()
    private val target: Uri = Uri.parse("content://test/trening-podaci.json")

    private val source =
        JsonExportSource {
            reads++
            if (lockedSource) {
                null
            } else {
                JsonExportSnapshot("install", emptyMap(), BackupTableOrder.export.associateWith { emptyList() })
            }
        }

    private val destination =
        object : JsonExportDestination {
            override fun open(target: Uri): OutputStream {
                opened += target
                return output
            }

            override fun discard(target: Uri) {
                discarded += target
            }
        }

    @Before
    fun prepare() {
        Dispatchers.setMain(dispatcher)
        fixture = PodesavanjaFixture(folder.newFolder())
    }

    @After
    fun cleanUp() {
        fixture.close()
        Dispatchers.resetMain()
    }

    private fun useCase(source: JsonExportSource = this.source) =
        ExportJsonUseCase(source, destination, fixture.clock, "0.1.0 (100)", "2.0.0", io = dispatcher)

    private fun viewModel() = JsonExportViewModel(useCase()) { "trening-podaci-test.json" }

    @Test
    fun izborFajlaBezPotvrdeNeCitaNiUpisujeNista() {
        val vm = viewModel()
        vm.filePicked(target)
        vm.request()
        vm.filePicked(target)
        vm.pickerOpened()
        vm.filePicked(target)
        assertEquals(JsonExportState.Confirming, vm.state.value)
        assertEquals(0, reads)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun jednaPotvrdaPaPickerPaUpisSvihTabela() {
        val vm = viewModel()
        vm.request()
        assertEquals(JsonExportState.Confirming, vm.state.value)
        vm.confirm()
        assertEquals(JsonExportState.ChoosingFile, vm.state.value)
        assertEquals(0, reads)
        vm.pickerOpened()
        assertEquals(JsonExportState.WaitingForFile, vm.state.value)
        vm.filePicked(target)
        assertEquals(JsonExportState.Done, vm.state.value)
        assertEquals(1, reads)
        assertEquals(listOf(target), opened)
        val text = output.toString(Charsets.UTF_8)
        BackupTableOrder.export.forEach { assertTrue("tabela $it", text.contains("\"$it\"")) }
    }

    @Test
    fun odustajanjeOdPickeraINeUpisuje() {
        val vm = viewModel()
        vm.request()
        vm.confirm()
        vm.pickerOpened()
        vm.filePicked(null)
        assertEquals(JsonExportState.Idle, vm.state.value)
        assertEquals(0, reads)
    }

    @Test
    fun odustajanjeOdUpozorenjaVracaNaPocetak() {
        val vm = viewModel()
        vm.request()
        vm.dismiss()
        assertEquals(JsonExportState.Idle, vm.state.value)
        vm.confirm()
        assertEquals(JsonExportState.Idle, vm.state.value)
    }

    @Test
    fun zakljucanaAplikacijaDajeGreskuBezUpisa() {
        lockedSource = true
        val vm = viewModel()
        vm.request()
        vm.confirm()
        vm.pickerOpened()
        vm.filePicked(target)
        assertEquals(JsonExportState.Failed(JsonExportFailure.LOCKED), vm.state.value)
        assertTrue(opened.isEmpty())
        assertEquals(listOf(target), discarded)
    }

    @Test
    fun prekidCitanjaZbogZakljucavanjaZavrsavaTok() {
        proveriPrekinutIzvoz { throw CancellationException("Aplikacija je zaključana") }
    }

    @Test
    fun otkazanaKorutinaNeOstavljaStanjeWriting() {
        proveriPrekinutIzvoz {
            currentCoroutineContext().cancel()
            awaitCancellation()
        }
    }

    private fun proveriPrekinutIzvoz(source: JsonExportSource) {
        val vm = JsonExportViewModel(useCase(source)) { "trening-podaci-test.json" }
        vm.request()
        vm.confirm()
        vm.pickerOpened()
        vm.filePicked(target)
        assertEquals(JsonExportState.Failed(JsonExportFailure.LOCKED), vm.state.value)
        assertTrue(opened.isEmpty())
        assertEquals(listOf(target), discarded)
    }

    private fun showScreen() {
        compose.setContent {
            TgTheme {
                PodaciScreen(fixture.dependencies(exportJson = useCase()), title = "Podaci")
            }
        }
    }

    private fun startedIntent(): Intent? = shadowOf(compose.activity).nextStartedActivityForResult?.intent

    @Test
    fun upozorenjeKazeDaFajlNijeSifrovanIPickerSeOtvaraTekPosleJednePotvrde() {
        showScreen()
        compose
            .onNodeWithTag(EXPORT_BUTTON_TAG)
            .performScrollTo()
            .assertHeightIsAtLeast(56.dp)
            .performClick()
        compose.onNodeWithText("Fajl nije šifrovan").assertExists()
        compose
            .onNode(
                hasText("nije šifrovan", substring = true, ignoreCase = true) and hasText("backup", substring = true),
            ).assertExists()
        assertNull("picker ne sme pre potvrde", startedIntent())
        assertEquals(0, reads)

        compose.onNodeWithText("Odustani").performClick()
        compose.waitForIdle()
        assertEquals(0, compose.onAllNodes(hasText("Fajl nije šifrovan")).fetchSemanticsNodes().size)
        assertNull(startedIntent())

        compose.onNodeWithTag(EXPORT_BUTTON_TAG).performScrollTo().performClick()
        compose.onNodeWithText("Izvezi nešifrovano").performClick()
        compose.waitForIdle()
        val intent = startedIntent()
        assertNotNull("posle potvrde otvara se sistemski picker", intent)
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, intent?.action)
        assertEquals("application/json", intent?.type)
        assertEquals("trening-podaci-20261116-0900.json", intent?.getStringExtra(Intent.EXTRA_TITLE))
        assertEquals(0, reads)
    }
}

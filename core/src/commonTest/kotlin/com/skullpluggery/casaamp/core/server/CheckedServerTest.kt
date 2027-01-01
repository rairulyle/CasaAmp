package com.skullpluggery.casaamp.core.server

import com.skullpluggery.casaamp.core.api.CertificateUntrustedException
import com.skullpluggery.casaamp.core.api.ClientCertificateRequiredException
import com.skullpluggery.casaamp.core.api.LocalNetworkDeniedException
import com.skullpluggery.casaamp.core.api.ServerInfo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CheckedServerTest {
    private val asked = mutableListOf<String>()
    private val answers = mutableMapOf<String, ServerInfo?>()
    private val info: suspend (String) -> ServerInfo? = { asked += it; answers[it] }

    @Test fun anAddressIsCheckedOnceTheTypingSettles() = runTest {
        answers["https://music.example.com"] = ServerInfo("srv", "2.10.16", 65, "Home")
        val text = MutableStateFlow("music.example")
        val seen = mutableListOf<ServerCheck>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { text.checkedServers(info).collect { seen += it } }
        advanceTimeBy(300); text.value = "music.example.co"
        advanceTimeBy(300); text.value = "music.example.com"
        advanceTimeBy(599); runCurrent()
        assertEquals(emptyList(), asked)
        advanceTimeBy(2); runCurrent()
        assertEquals(listOf("https://music.example.com"), asked)
        assertEquals(ServerCheck(CheckedServer("https://music.example.com", "Home", "srv")), seen.last())
    }

    @Test fun changingTheAddressForgetsTheCheckedServerAtOnce() = runTest {
        answers["https://music.example.com"] = ServerInfo("srv", "2.10.16", 65, "Home")
        val text = MutableStateFlow("music.example.com")
        val seen = mutableListOf<ServerCheck>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { text.checkedServers(info).collect { seen += it } }
        advanceTimeBy(1_000)
        text.value = "music.example.com:8095"
        assertEquals(ServerCheck(checking = true), seen.last())
        text.value = "not an address"
        assertEquals(ServerCheck(), seen.last())
    }

    @Test fun anAddressThatIsNotASupportedServerIsNotChecked() = runTest {
        answers["https://old.example.com"] = ServerInfo("srv", "2.9.0", 44, "Old")
        val text = MutableStateFlow("old.example.com")
        val seen = mutableListOf<ServerCheck>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { text.checkedServers(info).collect { seen += it } }
        advanceTimeBy(1_000)
        text.value = "silent.example.com"; advanceTimeBy(1_000)
        text.value = "not an address"; advanceTimeBy(1_000)
        assertEquals(listOf("https://old.example.com", "https://silent.example.com"), asked)
        assertTrue(seen.all { it.server == null })
        assertEquals(ServerCheck(), seen.last())
    }

    @Test fun aServerThatIsTooOldSaysSo() = runTest {
        answers["https://old.example.com"] = ServerInfo("srv", "2.9.0", 44, "Old")
        val seen = mutableListOf<ServerCheck>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { MutableStateFlow("old.example.com").checkedServers(info).collect { seen += it } }
        advanceTimeBy(1_000)
        assertEquals(ServerCheck(tooOld = true), seen.last())
    }

    @Test fun anAddressThatWantsACertificateSaysSoAndIsAskedAgain() = runTest {
        var refuses = true
        val again = MutableStateFlow(0)
        val seen = mutableListOf<ServerCheck>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            MutableStateFlow("music.example.com").checkedServers(
                info = { if (refuses) throw ClientCertificateRequiredException() else ServerInfo("srv", "2.10.16", 65, "Home") },
                again = again,
            ).collect { seen += it }
        }
        advanceTimeBy(1_000)
        assertEquals(ServerCheck(certificateWanted = true), seen.last())
        refuses = false
        again.value++; advanceTimeBy(1_000)
        assertEquals(ServerCheck(CheckedServer("https://music.example.com", "Home", "srv")), seen.last())
    }

    @Test fun anAddressTheSystemKeepsTheAppFromSaysSo() = runTest {
        val seen = mutableListOf<ServerCheck>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            MutableStateFlow("nas.local").checkedServers({ throw LocalNetworkDeniedException() }).collect { seen += it }
        }
        advanceTimeBy(1_000)
        assertEquals(ServerCheck(localNetworkWanted = true), seen.last())
    }

    @Test fun anAddressWhoseCertificateIsNotTrustedSaysSo() = runTest {
        val seen = mutableListOf<ServerCheck>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            MutableStateFlow("music.example.com").checkedServers({ throw CertificateUntrustedException() }).collect { seen += it }
        }
        advanceTimeBy(1_000)
        assertEquals(ServerCheck(certificateUntrusted = true), seen.last())
    }

    @Test fun aServerWithoutAUsableNameIsNamedByItsHost() = runTest {
        answers["http://192.0.2.7:8095"] = ServerInfo("srv", "2.10.16", 65, " \u202E ")
        val seen = mutableListOf<ServerCheck>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            MutableStateFlow("http://192.0.2.7:8095").checkedServers(info).collect { seen += it }
        }
        advanceTimeBy(1_000)
        assertEquals(ServerCheck(CheckedServer("http://192.0.2.7:8095", "192.0.2.7", "srv")), seen.last())
    }
}

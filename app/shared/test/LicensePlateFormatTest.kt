package incident.client

import incident.client.incidents.ui.components.formatDutchLicensePlate
import kotlin.test.Test
import kotlin.test.assertEquals

class LicensePlateFormatTest {
    @Test
    fun `dashes between letters and digits`() {
        assertEquals("AB-123-C", formatDutchLicensePlate("AB123C"))
        assertEquals("12-ABC-3", formatDutchLicensePlate("12ABC3"))
        assertEquals("X-999-XX", formatDutchLicensePlate("X999XX"))
        assertEquals("Z-797-HL", formatDutchLicensePlate("Z797HL"))
    }

    @Test
    fun `older sidecodes with two adjacent groups of the same type are split 2-2-2`() {
        assertEquals("AB-CD-12", formatDutchLicensePlate("ABCD12"))
        assertEquals("99-XX-XX", formatDutchLicensePlate("99XXXX"))
        assertEquals("XX-99-99", formatDutchLicensePlate("XX9999"))
        assertEquals("99-99-XX", formatDutchLicensePlate("9999XX"))
    }

    @Test
    fun `incomplete plate while typing`() {
        assertEquals("", formatDutchLicensePlate(""))
        assertEquals("A", formatDutchLicensePlate("A"))
        assertEquals("AB-12", formatDutchLicensePlate("AB12"))
        assertEquals("AB-CD-1", formatDutchLicensePlate("ABCD1"))
    }

    @Test
    fun `no dashes for a combination that is no Dutch sidecode`() {
        assertEquals("AB23C9", formatDutchLicensePlate("AB23C9"))
    }
}

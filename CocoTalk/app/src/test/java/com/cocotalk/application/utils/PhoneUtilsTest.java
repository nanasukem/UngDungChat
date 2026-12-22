package com.cocotalk.application.utils;

import static org.junit.Assert.*;

import org.junit.Test;

public class PhoneUtilsTest {
    @Test
    public void normalizePhone_convertsLeadingZero() {
        assertEquals("+84912345678", PhoneUtils.normalizePhone("0912345678"));
    }

    @Test
    public void normalizePhone_removesSeparators() {
        assertEquals("+84912345678", PhoneUtils.normalizePhone(" (091) 234-56.78 "));
    }

    @Test
    public void normalizePhone_acceptsCountryCodeForms() {
        assertEquals("+84912345678", PhoneUtils.normalizePhone("+84912345678"));
        assertEquals("+84912345678", PhoneUtils.normalizePhone("84912345678"));
        assertEquals("+84912345678", PhoneUtils.normalizePhone("+840912345678"));
        assertEquals("+84912345678", PhoneUtils.normalizePhone("912345678"));
    }

    @Test
    public void normalizePhone_returnsEmptyForMissingInput() {
        assertEquals("", PhoneUtils.normalizePhone(null));
        assertEquals("", PhoneUtils.normalizePhone("  - "));
    }

    @Test
    public void isValidPhone_acceptsVietnameseMobile() {
        assertTrue(PhoneUtils.isValidPhone("0912345678"));
        assertTrue(PhoneUtils.isValidPhone("+84912345678"));
    }

    @Test
    public void isValidPhone_rejectsShortLongAndLetters() {
        assertFalse(PhoneUtils.isValidPhone("0912"));
        assertFalse(PhoneUtils.isValidPhone("091234567890"));
        assertFalse(PhoneUtils.isValidPhone("09abc45678"));
        assertFalse(PhoneUtils.isValidPhone(null));
    }

    @Test
    public void formatDisplayPhone_groupsTenDigits() {
        assertEquals("0912 345 678", PhoneUtils.formatDisplayPhone("+84912345678"));
    }

    @Test
    public void formatDisplayPhone_keepsUnknownLength() {
        assertEquals("+8491", PhoneUtils.formatDisplayPhone("+8491"));
        assertEquals("", PhoneUtils.formatDisplayPhone(null));
    }
}

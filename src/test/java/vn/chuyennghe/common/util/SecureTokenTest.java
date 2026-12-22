package vn.chuyennghe.common.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SecureTokenTest {
    @Test void generatedTokenHasExpectedFormatAndDatabaseHashDiffers() {
        String raw = SecureToken.generate();
        assertTrue(SecureToken.hasValidFormat(raw));
        assertEquals(64, raw.length());
        assertNotEquals(raw, SecureToken.hash(raw));
        assertEquals(SecureToken.hash(raw), SecureToken.hash(raw));
    }

    @Test void rejectsHugeOrMalformedTokensBeforeLookup() {
        assertFalse(SecureToken.hasValidFormat("a".repeat(10000)));
        assertFalse(SecureToken.hasValidFormat("z".repeat(64)));
    }
}

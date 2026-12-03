package fr.smpchillout;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PasswordsTest {

    @Test
    void rightPasswordMatchesWrongOneDoesNot() {
        String salt = Passwords.newSalt();
        String hash = Passwords.hash("chill123", salt);
        assertTrue(Passwords.matches("chill123", salt, hash));
        assertFalse(Passwords.matches("chill124", salt, hash));
        assertFalse(Passwords.matches("", salt, hash));
    }

    @Test
    void samePasswordGivesDifferentHashesWithDifferentSalts() {
        assertNotEquals(Passwords.hash("chill123", Passwords.newSalt()), Passwords.hash("chill123", Passwords.newSalt()));
    }
}

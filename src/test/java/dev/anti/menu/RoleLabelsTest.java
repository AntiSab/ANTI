package dev.anti.menu;

import dev.anti.core.Role;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RoleLabelsTest {
    @Test
    void everyEditableRoleHasADistinctRussianLabel() {
        Set<String> seen = new HashSet<>();
        for (Role r : RoleLabels.editable()) {
            String label = RoleLabels.of(r);
            assertFalse(label.isBlank(), r.name());
            assertTrue(seen.add(label), "повторяется подпись: " + label);
        }
        assertEquals(Role.values().length - 1, RoleLabels.editable().size());
        assertFalse(RoleLabels.editable().contains(Role.AIR));
    }

    @Test
    void keyRolesAreEditableAndUnique() {
        assertEquals(RoleLabels.keyRoles().size(), new HashSet<>(RoleLabels.keyRoles()).size());
        assertTrue(RoleLabels.editable().containsAll(RoleLabels.keyRoles()));
    }
}

package dev.rfilm.client.projection;

import net.minecraft.core.SectionPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OccluderStoreTest {
    private static final long SECTION = SectionPos.asLong(-1, 4, 2);

    private static boolean occupied(OccluderStore store, int x, int y, int z) {
        int[] words = store.words(SectionPos.asLong(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(y),
            SectionPos.blockToSectionCoord(z)));
        int bit = OccluderStore.bitIndex(x, y, z);
        return words != null && (words[bit >>> 5] & 1 << (bit & 31)) != 0;
    }

    @Test
    void sharedSectionsStayUntilTheLastUserReleasesThem() {
        OccluderStore store = new OccluderStore();
        store.retain(SECTION);
        store.retain(SECTION);
        int slot = store.slot(SECTION);
        assertNotEquals(OccluderStore.EMPTY_SLOT, slot);
        assertEquals(1, store.sectionCount());
        store.release(SECTION);
        assertEquals(slot, store.slot(SECTION), "one user left");
        store.release(SECTION);
        assertFalse(store.tracks(SECTION));
        assertEquals(OccluderStore.EMPTY_SLOT, store.slot(SECTION));
    }

    @Test
    void freedSlotsAreReusedAndStartEmpty() {
        OccluderStore store = new OccluderStore();
        store.retain(SECTION);
        int slot = store.slot(SECTION);
        store.set(-16, 64, 32, true);
        store.release(SECTION);
        store.changedSlots().clear();
        long other = SectionPos.asLong(7, 0, 7);
        store.retain(other);
        assertEquals(slot, store.slot(other));
        assertTrue(store.changedSlots().contains(slot), "the reused slot's old contents must be overwritten");
        assertArrayEquals(new int[OccluderStore.WORDS_PER_SECTION], store.wordsAt(slot));
    }

    @Test
    void blockChangesFlipOneBitAndMarkTheSlot() {
        OccluderStore store = new OccluderStore();
        store.retain(SECTION);
        store.changedSlots().clear();
        // Section (-1, 4, 2) spans x -16..-1, y 64..79, z 32..47.
        assertTrue(store.set(-3, 70, 40, true));
        assertTrue(occupied(store, -3, 70, 40));
        assertFalse(occupied(store, -2, 70, 40));
        assertFalse(store.set(-3, 70, 40, true), "no change");
        assertTrue(store.changedSlots().contains(store.slot(SECTION)));
        assertTrue(store.set(-3, 70, 40, false));
        assertFalse(occupied(store, -3, 70, 40));
        assertFalse(store.set(100, 70, 40, true), "untracked section");
    }

    @Test
    void scansReplaceContentsAndReportChanges() {
        OccluderStore store = new OccluderStore();
        store.retain(SECTION);
        assertTrue(store.unscanned().contains(SECTION), "new sections wait for a scan");
        int[] words = new int[OccluderStore.WORDS_PER_SECTION];
        assertFalse(store.fill(SECTION, words), "still empty");
        assertTrue(store.unscanned().isEmpty());
        int bit = OccluderStore.bitIndex(5, 6, 7);
        words[bit >>> 5] |= 1 << (bit & 31);
        store.rescan(SECTION);
        assertTrue(store.fill(SECTION, words));
        assertTrue(occupied(store, -16 + 5, 64 + 6, 32 + 7));
        store.rescan(SectionPos.asLong(9, 9, 9));
        assertFalse(store.unscanned().contains(SectionPos.asLong(9, 9, 9)), "untracked sections are not scanned");
    }

    @Test
    void bitsFollowTheShadersOrder() {
        assertEquals(0, OccluderStore.bitIndex(0, 0, 0));
        assertEquals(1, OccluderStore.bitIndex(1, 0, 0));
        assertEquals(16, OccluderStore.bitIndex(0, 0, 1));
        assertEquals(256, OccluderStore.bitIndex(0, 1, 0));
        assertEquals(4095, OccluderStore.bitIndex(-1, -1, -1));
    }
}

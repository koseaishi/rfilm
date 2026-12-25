package dev.rfilm.client.projection;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.SectionPos;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;

/// Which blocks stop a projector's beam, for every chunk section some beam reaches. Kept per section rather than per
/// projector so that projectors near each other share both the scanning and the copy on the GPU.
///
/// Bit `(y << 8) | (z << 4) | x` of a section is set when the block at those section-local coordinates occludes;
/// the projection shader reads them in the same order. Each section has a slot in the GPU copy. Slot [#EMPTY_SLOT] is
/// never given out and stays all zero, standing in for sections that have no slot (above or below the world).
///
/// Client thread only.
final class OccluderStore {
    static final int WORDS_PER_SECTION = SectionPos.SECTION_SIZE * SectionPos.SECTION_SIZE * SectionPos.SECTION_SIZE / Integer.SIZE;
    static final int EMPTY_SLOT = 0;

    private static final class Section {
        final int slot;
        final int[] words = new int[WORDS_PER_SECTION];
        int references;

        Section(int slot) {
            this.slot = slot;
        }
    }

    private final Long2ObjectMap<Section> sections = new Long2ObjectOpenHashMap<>();
    private final Int2ObjectMap<Section> bySlot = new Int2ObjectOpenHashMap<>();
    private final IntArrayList freeSlots = new IntArrayList();
    private int slotCount = EMPTY_SLOT + 1;
    private final LongSet unscanned = new LongOpenHashSet();
    private final IntSet changedSlots = new IntOpenHashSet();

    static int bitIndex(int x, int y, int z) {
        return (y & 15) << 8 | (z & 15) << 4 | (x & 15);
    }

    /// Starts tracking the section (or counts one more user of it). A new section reads as empty until it is
    /// [#fill]ed from the level.
    void retain(long section) {
        Section entry = sections.get(section);
        if (entry == null) {
            int slot = freeSlots.isEmpty() ? slotCount++ : freeSlots.removeInt(freeSlots.size() - 1);
            entry = new Section(slot);
            sections.put(section, entry);
            bySlot.put(slot, entry);
            unscanned.add(section);
            changedSlots.add(slot);
        }
        entry.references++;
    }

    void release(long section) {
        Section entry = sections.get(section);
        if (entry == null || --entry.references > 0) {
            return;
        }
        sections.remove(section);
        bySlot.remove(entry.slot);
        unscanned.remove(section);
        changedSlots.remove(entry.slot);
        freeSlots.add(entry.slot);
    }

    boolean tracks(long section) {
        return sections.containsKey(section);
    }

    int slot(long section) {
        Section entry = sections.get(section);
        return entry == null ? EMPTY_SLOT : entry.slot;
    }

    int @Nullable [] words(long section) {
        Section entry = sections.get(section);
        return entry == null ? null : entry.words;
    }

    /// The words of the section in `slot`, or null for a free slot (whose GPU copy nobody reads).
    int @Nullable [] wordsAt(int slot) {
        Section entry = bySlot.get(slot);
        return entry == null ? null : entry.words;
    }

    /// Every slot below this has been given out at some point; the GPU copy needs room for all of them.
    int slotCount() {
        return slotCount;
    }

    /// Whether the block changed between occluding and not, in a tracked section.
    boolean set(int x, int y, int z, boolean occludes) {
        Section entry = sections.get(SectionPos.asLong(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(y),
            SectionPos.blockToSectionCoord(z)));
        if (entry == null) {
            return false;
        }
        int bit = bitIndex(x, y, z);
        int word = entry.words[bit >>> 5];
        int updated = occludes ? word | 1 << (bit & 31) : word & ~(1 << (bit & 31));
        if (updated == word) {
            return false;
        }
        entry.words[bit >>> 5] = updated;
        changedSlots.add(entry.slot);
        return true;
    }

    /// Asks for the section to be read from the level again, when its chunk was loaded, replaced or unloaded.
    void rescan(long section) {
        if (sections.containsKey(section)) {
            unscanned.add(section);
        }
    }

    LongSet unscanned() {
        return unscanned;
    }

    /// Replaces the section's contents with a fresh scan, and reports whether they changed.
    boolean fill(long section, int[] words) {
        unscanned.remove(section);
        Section entry = sections.get(section);
        if (entry == null || Arrays.equals(entry.words, words)) {
            return false;
        }
        System.arraycopy(words, 0, entry.words, 0, WORDS_PER_SECTION);
        changedSlots.add(entry.slot);
        return true;
    }

    /// The slots whose GPU copy is out of date; the caller uploads them and clears the set.
    IntSet changedSlots() {
        return changedSlots;
    }

    int sectionCount() {
        return sections.size();
    }

    void clear() {
        sections.clear();
        bySlot.clear();
        freeSlots.clear();
        slotCount = EMPTY_SLOT + 1;
        unscanned.clear();
        changedSlots.clear();
    }
}

package com.github.auties00.smalt.image.jxl.internal.modular;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the pruning of a tree for a channel into a holder that is used again: the tree
 * {@link MaTree#prune(int, int, int, MaTree.Pruned)} leaves in a holder that held other trees, and what it reports of
 * it, equal those of a pruning that allocates its arrays and marks the nodes it reached.
 */
@DisplayName("JPEG XL MA tree pruning")
class MaTreePruneTest {
    private static final int LOCAL_PROPERTIES = 16;

    private static final int[] GRADIENT_VALUES = {-Predictors.LOOKUP_RANGE - 1, -Predictors.LOOKUP_RANGE, -1, 0, 7,
            Predictors.LOOKUP_RANGE - 2};

    private static final int[] OTHER_VALUES = {-9000, -2, -1, 0, 1, 2, 3, 9000};

    // The tree a channel uses, in arrays of its own, and what it needs.
    private record Copy(int[] property, int[] value, int[] left, int[] right, int[] multiplier, int maxPrev,
                        boolean usesWeighted) {
        // Whether a gradient lookup table reads the tree, from its definition: every node is in reach here.
        boolean gradientLookup() {
            for (var node = 0; node < property.length; node++) {
                var fits = property[node] < 0
                        ? right[node] == Predictors.GRADIENT && value[node] == 0 && multiplier[node] == 1
                        : property[node] == 9 && value[node] >= -Predictors.LOOKUP_RANGE - 1
                        && value[node] <= Predictors.LOOKUP_RANGE - 2;
                if (!fits) {
                    return false;
                }
            }
            return property[0] >= 0;
        }
    }

    // What the decoder reads of the holder, which must agree with the walk the encoder decides by.
    private static boolean gradientLookup(MaTree.Pruned pruned) {
        var walked = Predictors.usesGradientLookup(pruned.property(), pruned.value(), pruned.left(), pruned.right(),
                pruned.multiplier(), 0, -1, -1);
        assertEquals(walked, pruned.gradientLookup());
        return pruned.gradientLookup();
    }

    private static int resolve(MaTree tree, int node, int channel, int stream, int prevChannels) {
        while (tree.property[node] >= 0) {
            var property = tree.property[node];
            int known;
            if (property == 0) {
                known = channel;
            } else if (property == 1) {
                known = stream;
            } else if (property >= LOCAL_PROPERTIES && (property - LOCAL_PROPERTIES) / 4 >= prevChannels) {
                known = 0;
            } else {
                return node;
            }
            node = known > tree.value[node] ? tree.left[node] : tree.right[node];
        }
        return node;
    }

    private static Copy copy(MaTree tree, int channel, int stream, int prevChannels) {
        var order = new int[tree.size()];
        var mapped = new int[tree.size()];
        Arrays.fill(mapped, -1);
        var count = 0;
        var root = resolve(tree, 0, channel, stream, prevChannels);
        order[count] = root;
        mapped[root] = count++;
        for (var i = 0; i < count; i++) {
            var node = order[i];
            if (tree.property[node] < 0) {
                continue;
            }
            for (var child : new int[]{tree.left[node], tree.right[node]}) {
                var target = resolve(tree, child, channel, stream, prevChannels);
                if (mapped[target] < 0) {
                    order[count] = target;
                    mapped[target] = count++;
                }
            }
        }
        var property = new int[count];
        var value = new int[count];
        var left = new int[count];
        var right = new int[count];
        var multiplier = new int[count];
        var maxPrev = 0;
        var usesWeighted = false;
        for (var i = 0; i < count; i++) {
            var node = order[i];
            property[i] = tree.property[node];
            value[i] = tree.value[node];
            if (tree.property[node] >= 0) {
                left[i] = mapped[resolve(tree, tree.left[node], channel, stream, prevChannels)];
                right[i] = mapped[resolve(tree, tree.right[node], channel, stream, prevChannels)];
                if (tree.property[node] == 15) {
                    usesWeighted = true;
                } else if (tree.property[node] >= LOCAL_PROPERTIES) {
                    maxPrev = Math.max(maxPrev, (tree.property[node] - LOCAL_PROPERTIES) / 4 + 1);
                }
            } else {
                left[i] = tree.left[node];
                right[i] = tree.right[node];
                multiplier[i] = tree.multiplier[node];
                usesWeighted |= tree.right[node] == Predictors.WEIGHTED;
            }
        }
        return new Copy(property, value, left, right, multiplier, maxPrev, usesWeighted);
    }

    // A tree in the order the bitstream lists its nodes. A gradient tree decides, apart from the decisions that may
    // not depend on the sample, on the gradient property only, mostly within the range of a lookup table.
    private static MaTree tree(Random random, int decisions, boolean gradient) {
        var capacity = 2 * decisions + 1;
        var property = new int[capacity];
        var value = new int[capacity];
        var left = new int[capacity];
        var right = new int[capacity];
        var multiplier = new int[capacity];
        var size = 0;
        var pending = 1;
        var leaves = 0;
        var decided = 0;
        while (pending > 0) {
            pending--;
            if (decided < decisions && random.nextInt(4) != 0) {
                var kind = random.nextInt(10);
                if (kind < 3) {
                    property[size] = random.nextInt(2);
                    value[size] = random.nextInt(5) - 1;
                } else if (kind < 5) {
                    property[size] = LOCAL_PROPERTIES + random.nextInt(12);
                    value[size] = random.nextInt(5) - 2;
                } else if (gradient) {
                    property[size] = 9;
                    value[size] = random.nextInt(20) == 0 ? Predictors.LOOKUP_RANGE - 1
                            : GRADIENT_VALUES[random.nextInt(GRADIENT_VALUES.length)];
                } else {
                    property[size] = 2 + random.nextInt(14);
                    value[size] = OTHER_VALUES[random.nextInt(OTHER_VALUES.length)];
                }
                left[size] = size + pending + 1;
                right[size] = size + pending + 2;
                pending += 2;
                decided++;
            } else {
                var plain = gradient && random.nextInt(20) != 0;
                property[size] = -1;
                value[size] = plain ? 0 : random.nextInt(5) - 2;
                left[size] = leaves++;
                right[size] = plain ? Predictors.GRADIENT : random.nextInt(14);
                multiplier[size] = plain ? 1 : 1 + random.nextInt(3);
            }
            size++;
        }
        return new MaTree(Arrays.copyOf(property, size), Arrays.copyOf(value, size), Arrays.copyOf(left, size),
                Arrays.copyOf(right, size), Arrays.copyOf(multiplier, size), null);
    }

    // Prunes into the holder and compares the tree it then holds with the copy, node by node.
    private static Copy assertSameAsCopy(MaTree tree, MaTree.Pruned pruned, int channel, int stream,
                                         int prevChannels) {
        tree.prune(channel, stream, prevChannels, pruned);
        var copy = copy(tree, channel, stream, prevChannels);
        var where = "channel " + channel + ", stream " + stream + ", " + prevChannels + " previous channels";
        assertEquals(copy.maxPrev(), pruned.maxPrev(), where);
        assertEquals(copy.usesWeighted(), pruned.usesWeighted(), where);
        assertEquals(copy.gradientLookup(), gradientLookup(pruned), where);
        assertEquals(copy.property()[0] < 0, pruned.isLeaf(), where);
        for (var node = 0; node < copy.property().length; node++) {
            assertEquals(copy.property()[node], pruned.property()[node], where);
            assertEquals(copy.value()[node], pruned.value()[node], where);
            assertEquals(copy.left()[node], pruned.left()[node], where);
            assertEquals(copy.right()[node], pruned.right()[node], where);
            if (copy.property()[node] < 0) {
                assertEquals(copy.multiplier()[node], pruned.multiplier()[node], where);
            }
        }
        return copy;
    }

    @Test
    @DisplayName("random trees pruned one after another in one holder equal their copies")
    void randomTrees() {
        var random = new Random(9);
        var pruned = new MaTree.Pruned();
        var lookups = 0;
        var weighted = 0;
        var previous = 0;
        var resolvedBelow = 0;
        var smaller = 0;
        var last = 0;
        for (var round = 0; round < 3000; round++) {
            var tree = tree(random, 1 + random.nextInt(24), round % 2 == 0);
            for (var channel = 0; channel < 3; channel++) {
                for (var stream = 0; stream < 3; stream++) {
                    for (var prevChannels = 0; prevChannels <= 3; prevChannels++) {
                        var copy = assertSameAsCopy(tree, pruned, channel, stream, prevChannels);
                        var nodes = copy.property().length;
                        lookups += copy.gradientLookup() ? 1 : 0;
                        weighted += copy.usesWeighted() ? 1 : 0;
                        previous += copy.maxPrev() > 0 ? 1 : 0;
                        resolvedBelow += nodes < tree.size() && copy.property()[0] == tree.property[0]
                                && copy.value()[0] == tree.value[0] && tree.property[0] > 1 ? 1 : 0;
                        smaller += nodes < last ? 1 : 0;
                        last = nodes;
                    }
                }
            }
        }
        // the trees drawn reach every case: a lookup table, the weighted predictor, previous channels, decisions that
        // do not depend on the sample below ones that do, and a tree smaller than the one the holder held
        assertTrue(lookups > 1000 && weighted > 1000 && previous > 1000 && resolvedBelow > 1000 && smaller > 1000,
                lookups + " " + weighted + " " + previous + " " + resolvedBelow + " " + smaller);
    }

    @Test
    @DisplayName("a gradient tree below a decision on a previous channel that does not exist is read as a lookup table")
    void lookupBelowMissingChannel() {
        // previous channel 0 > 0 ? (gradient > 5 ? leaf : leaf) : (gradient > -3 ? leaf : leaf)
        var property = new int[]{LOCAL_PROPERTIES + 1, 9, 9, -1, -1, -1, -1};
        var value = new int[]{0, 5, -3, 0, 0, 0, 0};
        var left = new int[]{1, 3, 5, 0, 1, 2, 3};
        var right = new int[]{2, 4, 6, Predictors.GRADIENT, Predictors.GRADIENT, Predictors.GRADIENT,
                Predictors.GRADIENT};
        var multiplier = new int[]{0, 0, 0, 1, 1, 1, 1};
        var tree = new MaTree(property, value, left, right, multiplier, null);
        var pruned = new MaTree.Pruned();
        tree.prune(1, 0, 1, pruned);
        assertEquals(LOCAL_PROPERTIES + 1, pruned.property()[0]);
        assertFalse(gradientLookup(pruned));
        assertEquals(1, pruned.maxPrev());
        tree.prune(0, 0, 0, pruned);
        assertEquals(9, pruned.property()[0]);
        assertEquals(-3, pruned.value()[0]);
        assertTrue(gradientLookup(pruned));
        assertEquals(0, pruned.maxPrev());
    }

    @Test
    @DisplayName("trees that each need one decision more than the last seldom replace the arrays of the holder")
    void growingTrees() {
        // a chain of decisions, by turns on the column and on the stream index: a stream reaches the decisions on the
        // column above the first one on a stream index not below its own, and the leaves beside them
        var decisions = 2000;
        var size = 2 * decisions + 1;
        var property = new int[size];
        var value = new int[size];
        var left = new int[size];
        var right = new int[size];
        var multiplier = new int[size];
        for (var i = 0; i < decisions; i++) {
            var node = 2 * i;
            property[node] = i % 2 == 0 ? 3 : 1;
            value[node] = i;
            left[node] = node + 2;
            right[node] = node + 1;
        }
        for (var node = 1; node < size; node += node == size - 2 ? 1 : 2) {
            property[node] = -1;
            left[node] = node;
            multiplier[node] = 1;
        }
        var tree = new MaTree(property, value, left, right, multiplier, null);
        var pruned = new MaTree.Pruned();
        var replaced = 0;
        var allocated = 0L;
        var nodes = 0;
        for (var stream = 0; stream <= decisions; stream++) {
            var before = pruned.property();
            var copy = assertSameAsCopy(tree, pruned, 0, stream, 0);
            assertTrue(copy.property().length >= nodes);
            nodes = copy.property().length;
            if (pruned.property() != before) {
                replaced++;
                allocated += pruned.property().length;
            }
        }
        assertEquals(decisions + 1, nodes);
        assertTrue(replaced < 30, replaced + " replacements");
        // each replacement is at least half as long again as the last, and the last at most half as long again as
        // the largest tree: all of them together stay under four and a half times that tree
        assertTrue(2 * allocated <= 9L * nodes, allocated + " nodes allocated for a tree of " + nodes);
    }

    @Test
    @DisplayName("a pruned tree that needs a little more than the last gets arrays no longer than the whole tree")
    void nearlyWholeTree() {
        // 50 decisions on the column, a leaf beside each, then one on the stream index: stream 0 ends in a leaf,
        // stream 1 in a last decision with its two leaves
        var decisions = 50;
        var size = 2 * decisions + 5;
        var property = new int[size];
        var value = new int[size];
        var left = new int[size];
        var right = new int[size];
        var multiplier = new int[size];
        Arrays.fill(property, -1);
        Arrays.fill(multiplier, 1);
        for (var i = 0; i < decisions; i++) {
            property[2 * i] = 3;
            value[2 * i] = i;
            left[2 * i] = 2 * i + 1;
            right[2 * i] = 2 * i + 2;
        }
        var last = 2 * decisions;
        property[last] = 1;
        left[last] = last + 1;
        right[last] = last + 2;
        property[last + 1] = 3;
        left[last + 1] = last + 3;
        right[last + 1] = last + 4;
        var tree = new MaTree(property, value, left, right, multiplier, null);
        var pruned = new MaTree.Pruned();
        assertEquals(size - 4, assertSameAsCopy(tree, pruned, 0, 0, 0).property().length);
        assertEquals(size - 2, assertSameAsCopy(tree, pruned, 0, 1, 0).property().length);
        assertEquals(size, pruned.property().length);
    }

    @Test
    @DisplayName("a gradient tree far deeper than wide is read as a lookup table, unless one leaf is not a gradient")
    void deepLookup() {
        // 300 decisions, each with a leaf to its left and the next decision to its right: on the gradient, or, for
        // every seventh, on the stream index, which is known and leads to the next decision
        var decisions = 300;
        var size = 2 * decisions + 1;
        var property = new int[size];
        var value = new int[size];
        var left = new int[size];
        var right = new int[size];
        var multiplier = new int[size];
        for (var i = 0; i < decisions; i++) {
            var node = 2 * i;
            property[node] = i % 7 == 3 ? 1 : 9;
            value[node] = i % 7 == 3 ? i : i - 150;
            left[node] = node + 1;
            right[node] = node + 2;
        }
        for (var node = 1; node < size; node += node == size - 2 ? 1 : 2) {
            property[node] = -1;
            left[node] = node;
            right[node] = Predictors.GRADIENT;
            multiplier[node] = 1;
        }
        assertTrue(Predictors.usesGradientLookup(property, value, left, right, multiplier, 0, 0, 0));
        right[size - 1] = Predictors.WEIGHTED;
        assertFalse(Predictors.usesGradientLookup(property, value, left, right, multiplier, 0, 0, 0));
    }
}

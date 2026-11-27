/* Ports jxl-oxide 0.12.6 (crates/jxl-modular: the MA tree) and libjxl (lib/jxl/modular/encoding/dec_ma.cc:
   DecodeTree). Copyright Wonwoo Choi and the jxl-oxide contributors, and the JPEG XL Project Authors; MIT License and
   BSD 3-Clause License. Modified for Smalt. */
package com.github.auties00.smalt.image.jxl.internal.modular;

import com.github.auties00.smalt.MediaException;
import com.github.auties00.smalt.image.jxl.internal.bitstream.JxlBitReader;
import com.github.auties00.smalt.image.jxl.internal.entropy.EntropyDecoder;

import java.util.Arrays;

/**
 * Holds a meta-adaptive (MA) tree and the entropy decoder of its leaves (ISO/IEC 18181-1 section
 * H.4).
 *
 * <p>Each decision node compares one property of the sample being decoded with a value and
 * continues to its left child when the property is greater, to its right child otherwise; each
 * leaf names a context, a predictor, an offset and a multiplier. The tree is stored in arrays, in
 * the breadth-first order the bitstream lists its nodes.
 *
 * <p>Instances are immutable; {@link #decoder()} returns the shared template that each stream
 * copies with {@link EntropyDecoder#copy()}.
 *
 * @implNote This implementation takes the node order from libjxl and the validity limits from
 * jxl-oxide.
 */
public final class MaTree {
    /**
     * The largest tree depth accepted.
     */
    private static final int DEPTH_LIMIT = 2048;

    /**
     * The largest depth of a tree the lossless encoder writes, which {@link TreeLearner} stops at, and of a bounded
     * tree.
     *
     * @implNote This implementation leaves room above the deepest trees measured: over synthetic images of noise,
     * bands and blocks at efforts 1 to 10, the encoder learned trees up to 25 decisions deep at 512x512, 30 at
     * 1024x1024, 37 at 2048x2048 and 38 at 4096x1024, and up to 8 deep for 142 textures of 16x16 to 128x128 pixels.
     */
    static final int BOUNDED_DEPTH = 64;

    /**
     * The most nodes, per sample of a frame, that pruning the tree of a bounded frame copies: the tree is pruned for
     * every channel of the stream of every group.
     *
     * @implNote This implementation allows about twice the largest tree measured: at efforts 1 to 10, the encoder's
     * trees came to at most 7.7 nodes per sample counted this way, for a 2048x2048 image of noise at effort 9.
     */
    private static final int BOUNDED_PRUNING = 16;

    /**
     * The number of properties that do not read a previous channel, the only ones of a bounded tree.
     */
    private static final int BOUNDED_PROPERTIES = 16;

    /**
     * The largest prefix code alphabet of the trees and residuals the lossless encoder writes, and of a bounded tree.
     */
    private static final int BOUNDED_ALPHABET = 256;

    /**
     * The property of each node, or -1 for a leaf.
     */
    final int[] property;

    /**
     * The split value of each decision node, or the offset of each leaf.
     */
    final int[] value;

    /**
     * The left child of each decision node, or the cluster of each leaf.
     */
    final int[] left;

    /**
     * The right child of each decision node, or the predictor of each leaf.
     */
    final int[] right;

    /**
     * The multiplier of each leaf.
     */
    final int[] multiplier;

    /**
     * The entropy decoder of the leaf contexts.
     */
    private final EntropyDecoder decoder;

    /**
     * Creates a tree.
     *
     * @param property the node properties
     * @param value the split values and leaf offsets
     * @param left the left children and leaf clusters
     * @param right the right children and leaf predictors
     * @param multiplier the leaf multipliers
     * @param decoder the leaf entropy decoder
     */
    MaTree(int[] property, int[] value, int[] left, int[] right, int[] multiplier, EntropyDecoder decoder) {
        this.property = property;
        this.value = value;
        this.left = left;
        this.right = right;
        this.multiplier = multiplier;
        this.decoder = decoder;
    }

    /**
     * Returns the most nodes the global tree of a frame may have.
     *
     * <p>Every tree is held to 1024 nodes and one node for 16 samples of the frame, and to 2^22 nodes. The tree of a
     * bounded frame is also held to the nodes that pruning it copies: each stream, the global one and that of each
     * group, prunes the tree for each of its channels, at most the channels of the frame and a palette for each of them
     * and one more, and those copies together hold at most 16 nodes per sample of the frame.
     *
     * @param samples the samples of the frame, over its color and extra channels
     * @param groups the number of groups of the frame
     * @param channels the number of color and extra channels of the frame
     * @param bounded whether the frame is held to what the lossless encoder writes, which stops at this limit
     * @return the limit, at least 1
     */
    public static long nodeLimit(long samples, int groups, int channels, boolean bounded) {
        var limit = Math.min(1L << 22, 1024 + samples / 16);
        if (bounded) {
            var prunings = (groups + 1L) * (2L * channels + 1);
            limit = Math.min(limit, Math.max(1, BOUNDED_PRUNING * samples / prunings));
        }
        return limit;
    }

    /**
     * Reads a tree and its leaf decoder.
     *
     * @param br the bitstream
     * @param nodeLimit the largest number of nodes accepted
     * @return the tree
     * @throws MediaException.Malformed if the tree is invalid, too large or too deep
     */
    public static MaTree read(JxlBitReader br, long nodeLimit) {
        return read(br, nodeLimit, false);
    }

    /**
     * Reads a tree and its leaf decoder, optionally holding them to what the lossless encoder writes, which bounds the
     * work of decoding a sample.
     *
     * <p>A bounded tree is at most 64 decisions deep and decides on none of the properties that read a previous
     * channel; its prefix codes and those of its leaves have at most 256 symbols.
     *
     * @param br the bitstream
     * @param nodeLimit the largest number of nodes accepted
     * @param bounded whether the tree is held to what the lossless encoder writes
     * @return the tree
     * @throws MediaException.Malformed if the tree is invalid, or, unless {@code bounded} is set, too large; or too
     * deep
     * @throws MediaException.Unsupported if {@code bounded} is set and the tree has more nodes than {@code nodeLimit}
     * or is not bounded, or a code is not
     */
    public static MaTree read(JxlBitReader br, long nodeLimit, boolean bounded) {
        var alphabetLimit = bounded ? BOUNDED_ALPHABET : 1 << 15;
        var treeDecoder = EntropyDecoder.read(br, 6, alphabetLimit);
        var leafCluster = treeDecoder.cluster(1);
        var single = treeDecoder.singleToken(leafCluster);
        if (single > 0) {
            throw new MediaException.Malformed("infinite MA tree");
        }
        treeDecoder.begin(br);
        var capacity = 16;
        var property = new int[capacity];
        var value = new int[capacity];
        var left = new int[capacity];
        var right = new int[capacity];
        var multiplier = new int[capacity];
        var size = 0;
        var toDecode = 1;
        var leaves = 0;
        while (toDecode > 0) {
            if (bounded && size >= nodeLimit) {
                throw ModularTransform.unbounded("a tree of more than " + nodeLimit + " nodes");
            }
            if (size >= nodeLimit || size >= 1 << 26) {
                throw new MediaException.Malformed("MA tree too large");
            }
            if (size == capacity) {
                capacity *= 2;
                property = Arrays.copyOf(property, capacity);
                value = Arrays.copyOf(value, capacity);
                left = Arrays.copyOf(left, capacity);
                right = Arrays.copyOf(right, capacity);
                multiplier = Arrays.copyOf(multiplier, capacity);
            }
            toDecode--;
            var prop = treeDecoder.readUint(br, 1);
            if (prop != 0) {
                if (prop < 0) {
                    throw new MediaException.Malformed("invalid MA tree property " + prop);
                }
                if (bounded && prop > BOUNDED_PROPERTIES) {
                    throw ModularTransform.unbounded("a tree that reads the previous channels");
                }
                property[size] = prop - 1;
                value[size] = unpackSigned(treeDecoder.readUint(br, 0));
                left[size] = size + toDecode + 1;
                right[size] = size + toDecode + 2;
                toDecode += 2;
            } else {
                var predictor = treeDecoder.readUint(br, 2);
                if (predictor < 0 || predictor > 13) {
                    throw new MediaException.Malformed("invalid modular predictor " + predictor);
                }
                var offset = unpackSigned(treeDecoder.readUint(br, 3));
                var mulLog = treeDecoder.readUint(br, 4);
                if (mulLog < 0 || mulLog > 30) {
                    throw new MediaException.Malformed("invalid MA tree multiplier");
                }
                var mulBits = treeDecoder.readUint(br, 5);
                if (mulBits < 0 || (long) mulBits > (1L << (31 - mulLog)) - 2) {
                    throw new MediaException.Malformed("invalid MA tree multiplier");
                }
                property[size] = -1;
                value[size] = offset;
                left[size] = leaves++;
                right[size] = predictor;
                multiplier[size] = (mulBits + 1) << mulLog;
            }
            size++;
        }
        treeDecoder.checkFinalState();
        var decoder = EntropyDecoder.read(br, leaves, alphabetLimit);
        var clusters = decoder.clusterMap();
        for (var i = 0; i < size; i++) {
            if (property[i] < 0) {
                left[i] = clusters[left[i]];
            }
        }
        checkDepth(property, left, right, size, bounded);
        return new MaTree(Arrays.copyOf(property, size), Arrays.copyOf(value, size), Arrays.copyOf(left, size),
                Arrays.copyOf(right, size), Arrays.copyOf(multiplier, size), decoder);
    }

    /**
     * Checks that no leaf lies deeper than {@link #DEPTH_LIMIT}.
     *
     * @param property the node properties
     * @param left the left children
     * @param right the right children
     * @param size the node count
     * @param bounded whether no leaf may lie deeper than {@link #BOUNDED_DEPTH} either
     * @throws MediaException.Malformed if the tree is too deep
     * @throws MediaException.Unsupported if {@code bounded} is set and the tree is deeper than a bounded one
     */
    private static void checkDepth(int[] property, int[] left, int[] right, int size, boolean bounded) {
        var depth = new int[size];
        for (var i = 0; i < size; i++) {
            if (property[i] >= 0) {
                var d = depth[i] + 1;
                if (d > DEPTH_LIMIT) {
                    throw new MediaException.Malformed("MA tree too deep");
                }
                if (bounded && d > BOUNDED_DEPTH) {
                    throw ModularTransform.unbounded("a tree deeper than " + BOUNDED_DEPTH + " decisions");
                }
                depth[left[i]] = d;
                depth[right[i]] = d;
            }
        }
    }

    /**
     * Maps an unsigned value to a signed one ({@code UnpackSigned}).
     *
     * @param value the unsigned value
     * @return the signed value
     */
    static int unpackSigned(int value) {
        return (value >>> 1) ^ -(value & 1);
    }

    /**
     * Returns the leaf entropy decoder.
     *
     * @return the shared template decoder
     */
    public EntropyDecoder decoder() {
        return decoder;
    }

    /**
     * Returns the number of nodes.
     *
     * @return the node count
     */
    public int size() {
        return property.length;
    }

    /**
     * Builds the tree a channel actually uses: decisions on the channel index, the stream index
     * and unavailable previous channels are resolved, and the remaining nodes are renumbered.
     *
     * @param channel the channel index
     * @param streamIndex the stream index
     * @param prevChannels the number of previous channels of the same size available
     * @param pruned the holder that receives the pruned tree, in a compact form for the sample decoder, in place of
     * the tree it held
     */
    void prune(int channel, int streamIndex, int prevChannels, Pruned pruned) {
        // A node has one parent, as read() numbers the children of every decision apart, so it is queued once, and
        // its number in the pruned tree is the count of the nodes queued before it.
        var order = pruned.queue(property.length);
        var count = 0;
        order[count++] = skip(0, channel, streamIndex, prevChannels);
        for (var i = 0; i < count; i++) {
            var node = order[i];
            if (property[node] >= 0) {
                order[count++] = skip(left[node], channel, streamIndex, prevChannels);
                order[count++] = skip(right[node], channel, streamIndex, prevChannels);
            }
        }
        pruned.reserve(count, property.length);
        var p = pruned.property;
        var v = pruned.value;
        var l = pruned.left;
        var r = pruned.right;
        var m = pruned.multiplier;
        var queued = 1;
        var maxPrev = 0;
        var usesWeighted = false;
        var splits = false;
        var lookup = true;
        for (var i = 0; i < count; i++) {
            var node = order[i];
            var prop = property[node];
            p[i] = prop;
            v[i] = value[node];
            if (prop < 0) {
                l[i] = left[node];
                r[i] = right[node];
                m[i] = multiplier[node];
                usesWeighted |= right[node] == Predictors.WEIGHTED;
                lookup &= Predictors.isLookupLeaf(right[node], value[node], multiplier[node]);
                continue;
            }
            if (prop == 15) {
                usesWeighted = true;
            } else if (prop >= 16) {
                maxPrev = Math.max(maxPrev, (prop - 16) / 4 + 1);
            }
            splits = true;
            lookup &= Predictors.isLookupSplit(prop, value[node]);
            l[i] = queued++;
            r[i] = queued++;
        }
        pruned.maxPrev = maxPrev;
        pruned.usesWeighted = usesWeighted;
        pruned.gradientLookup = splits && lookup;
    }

    /**
     * Follows decisions that do not depend on the sample: the channel and stream indices and the
     * properties of previous channels that do not exist (whose value is 0).
     *
     * @param node the starting node
     * @param channel the channel index
     * @param streamIndex the stream index
     * @param prevChannels the number of previous channels available
     * @return the first node that is a leaf or a sample-dependent decision
     */
    private int skip(int node, int channel, int streamIndex, int prevChannels) {
        while (property[node] >= 0) {
            var prop = property[node];
            int target;
            if (prop == 0) {
                target = channel;
            } else if (prop == 1) {
                target = streamIndex;
            } else if (prop >= 16 && (prop - 16) / 4 >= prevChannels) {
                target = 0;
            } else {
                return node;
            }
            node = target > value[node] ? left[node] : right[node];
        }
        return node;
    }

    /**
     * Holds the tree pruned for one channel, then for the next: {@link #prune(int, int, int, Pruned)} writes each
     * into the arrays the holder keeps, so the channels and streams that share a holder prune without allocating.
     *
     * <p>The tree held is the nodes of the arrays in reach of node 0; the nodes after them are left over from other
     * trees. A holder serves one thread at a time.
     *
     * @implNote This implementation makes the arrays of the nodes as long as the pruned trees need, not as long as the
     * whole tree: with arrays as long as the tree, a 2048x2048 image of noise under a tree of 221,000 nodes was
     * measured to decode about a seventh slower in a heap of 2 GiB.
     */
    public static final class Pruned {
        /**
         * The node of the whole tree each pruned node is copied from, in the order {@link #prune} reaches them; as
         * long as the largest tree pruned.
         */
        private int[] order = new int[0];

        /**
         * The node properties, -1 for leaves.
         */
        private int[] property = new int[0];

        /**
         * The split values and leaf offsets.
         */
        private int[] value = new int[0];

        /**
         * The left children and leaf clusters.
         */
        private int[] left = new int[0];

        /**
         * The right children and leaf predictors.
         */
        private int[] right = new int[0];

        /**
         * The leaf multipliers.
         */
        private int[] multiplier = new int[0];

        /**
         * The number of previous channels decisions read.
         */
        private int maxPrev;

        /**
         * Whether the weighted predictor or its error property is used.
         */
        private boolean usesWeighted;

        /**
         * Whether the tree is one libjxl's decoder reads through its gradient lookup table.
         */
        private boolean gradientLookup;

        /**
         * Constructs a holder of no tree yet.
         */
        public Pruned() {
        }

        /**
         * Returns the array {@link #prune} lists the nodes it reaches in.
         *
         * @param nodes the number of nodes of the tree to prune, all of which may be reached
         * @return the array, at least {@code nodes} long
         */
        private int[] queue(int nodes) {
            if (order.length < nodes) {
                order = new int[nodes];
            }
            return order;
        }

        /**
         * Makes room for a pruned tree: arrays too short for it are replaced by ones at least half as long again, so
         * that trees that each need a little more than the last do not each replace them, though no longer than the
         * tree that is pruned.
         *
         * @param nodes the number of nodes of the pruned tree
         * @param most the number of nodes of the tree that is pruned, which a pruned tree does not exceed
         */
        private void reserve(int nodes, int most) {
            if (property.length < nodes) {
                var capacity = Math.min(most, Math.max(nodes, property.length + (property.length >> 1)));
                property = new int[capacity];
                value = new int[capacity];
                left = new int[capacity];
                right = new int[capacity];
                multiplier = new int[capacity];
            }
        }

        /**
         * Returns the node properties.
         *
         * @return the property of each node, -1 for a leaf
         */
        int[] property() {
            return property;
        }

        /**
         * Returns the split values and leaf offsets.
         *
         * @return the value of each node
         */
        int[] value() {
            return value;
        }

        /**
         * Returns the left children and leaf clusters.
         *
         * @return the left child of each decision, or the cluster of each leaf
         */
        int[] left() {
            return left;
        }

        /**
         * Returns the right children and leaf predictors.
         *
         * @return the right child of each decision, or the predictor of each leaf
         */
        int[] right() {
            return right;
        }

        /**
         * Returns the leaf multipliers.
         *
         * @return the multiplier of each leaf
         */
        int[] multiplier() {
            return multiplier;
        }

        /**
         * Returns the number of previous channels decisions read.
         *
         * @return the number of previous channels
         */
        int maxPrev() {
            return maxPrev;
        }

        /**
         * Returns whether the weighted predictor or its error property is used.
         *
         * @return whether the tree needs the weighted predictor
         */
        boolean usesWeighted() {
            return usesWeighted;
        }

        /**
         * Returns whether the tree is one libjxl's decoder reads through its gradient lookup table: every split is
         * on the gradient property within the range of the table and every leaf is a gradient predictor without
         * offset and with multiplier 1, so that the property is the one
         * {@link Predictors#lookupGradient(int, int, int)} computes.
         *
         * @return whether the gradient lookup table reads the channel
         */
        boolean gradientLookup() {
            return gradientLookup;
        }

        /**
         * Returns whether the tree is a single leaf.
         *
         * @return whether node 0 is a leaf
         */
        boolean isLeaf() {
            return property[0] < 0;
        }
    }
}

"""Turns the JPEG-compressed 32x32 sprites back into clean pixel art and enlarges them."""

import numpy as np

BLACK = 0


def flatten_colours(rgb, mask, tolerance=30):
    """Merge JPEG noise into the few flat colours the sprite was drawn with.

    Clusters start from the most common colours; near-black pixels are the outline.
    Returns packed ARGB ints, 0 where the mask says the pixel is transparent.
    """
    pixels = rgb[mask].astype(np.int64)
    buckets, index, sizes = np.unique(
        pixels // 6, axis=0, return_inverse=True, return_counts=True)
    index = index.ravel()
    means = np.array([pixels[index == i].mean(axis=0) for i in range(len(buckets))])

    clusters, weights = [np.zeros(3)], [1]
    label = np.zeros(len(buckets), dtype=int)
    for i in np.argsort(-sizes):
        if means[i].max() < 48:
            continue                                    # stays in the BLACK cluster
        distances = [np.abs(means[i] - c).max() for c in clusters]
        nearest = int(np.argmin(distances))
        if nearest != BLACK and distances[nearest] <= tolerance:
            total = weights[nearest] + sizes[i]
            clusters[nearest] = (clusters[nearest] * weights[nearest] + means[i] * sizes[i]) / total
            weights[nearest] = total
            label[i] = nearest
        else:
            clusters.append(means[i])
            weights.append(sizes[i])
            label[i] = len(clusters) - 1

    colours = np.rint(np.array(clusters)[label[index]]).astype(np.int64)
    packed = np.zeros(mask.shape, dtype=np.int64)
    packed[mask] = (255 << 24) | (colours[:, 0] << 16) | (colours[:, 1] << 8) | colours[:, 2]
    return packed


def to_rgba(packed):
    channels = [(packed >> shift) & 255 for shift in (16, 8, 0, 24)]
    return np.stack(channels, axis=-1).astype(np.uint8)


def _luma(c):
    return (((c >> 16) & 255) + ((c >> 8) & 255) + (c & 255) + 1) * (256 - ((c >> 24) & 255))


def mmpx_2x(source):
    """MMPX style-preserving 2x magnification (McGuire and Gagiu, JCGT 2021)."""
    source = source.tolist()
    height, width = len(source), len(source[0])
    result = np.zeros((2 * height, 2 * width), dtype=np.int64)

    def at(x, y):
        return source[y][x] if 0 <= x < width and 0 <= y < height else 0

    for y in range(height):
        for x in range(width):
            A, B, C = at(x - 1, y - 1), at(x, y - 1), at(x + 1, y - 1)
            D, E, F = at(x - 1, y), at(x, y), at(x + 1, y)
            G, H, I = at(x - 1, y + 1), at(x, y + 1), at(x + 1, y + 1)
            J = K = L = M = E
            if not A == B == C == D == E == F == G == H == I:
                P, S, Q, R = at(x, y - 2), at(x, y + 2), at(x - 2, y), at(x + 2, y)
                lB, lD, lE, lF, lH = _luma(B), _luma(D), _luma(E), _luma(F), _luma(H)

                # 1:1 slopes
                if (D == B and D != H and D != F and (lE >= lD or E == A) and E in (A, C, G)
                        and (lE < lD or A != D or E != P or E != Q)):
                    J = D
                if (B == F and B != D and B != H and (lE >= lB or E == C) and E in (A, C, I)
                        and (lE < lB or C != B or E != P or E != R)):
                    K = B
                if (H == D and H != F and H != B and (lE >= lH or E == G) and E in (A, G, I)
                        and (lE < lH or G != H or E != S or E != Q)):
                    L = H
                if (F == H and F != B and F != D and (lE >= lF or E == I) and E in (C, G, I)
                        and (lE < lF or I != H or E != R or E != S)):
                    M = F

                # Intersections
                if E != F and E == C == I == D == Q and F == B == H and F != at(x + 3, y):
                    K = M = F
                if E != D and E == A == G == F == R and D == B == H and D != at(x - 3, y):
                    J = L = D
                if E != H and E == G == I == B == P and H == D == F and H != at(x, y + 3):
                    L = M = H
                if E != B and E == A == C == H == S and B == D == F and B != at(x, y - 3):
                    J = K = B
                if lB < lE and E == G == H == I == S and E not in (A, D, C, F):
                    J = K = B
                if lH < lE and E == A == B == C == P and E not in (D, G, I, F):
                    L = M = H
                if lF < lE and E == A == D == G == Q and E not in (B, C, I, H):
                    K = M = F
                if lD < lE and E == C == F == I == R and E not in (B, A, G, H):
                    J = L = D

                # 2:1 slopes
                if H != B:
                    if H not in (A, E, C):
                        if H == G == F == R and H not in (D, at(x + 2, y - 1)):
                            L = M
                        if H == I == D == Q and H not in (F, at(x - 2, y - 1)):
                            M = L
                    if B not in (I, G, E):
                        if B == A == F == R and B not in (D, at(x + 2, y + 1)):
                            J = K
                        if B == C == D == Q and B not in (F, at(x - 2, y + 1)):
                            K = J
                if F != D:
                    if D not in (I, E, C):
                        if D == A == H == S and D not in (B, at(x + 1, y + 2)):
                            J = L
                        if D == G == B == P and D not in (H, at(x + 1, y - 2)):
                            L = J
                    if F not in (E, A, G):
                        if F == C == H == S and F not in (B, at(x - 1, y + 2)):
                            K = M
                        if F == I == B == P and F not in (H, at(x - 1, y - 2)):
                            M = K
            result[2 * y][2 * x:2 * x + 2] = J, K
            result[2 * y + 1][2 * x:2 * x + 2] = L, M
    return result

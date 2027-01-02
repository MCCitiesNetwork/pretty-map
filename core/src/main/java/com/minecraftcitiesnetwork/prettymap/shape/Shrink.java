package com.minecraftcitiesnetwork.prettymap.shape;

import org.jetbrains.annotations.NotNull;

/** Brings a picture to another size: small ones dot by dot, large ones smoothly. */
final class Shrink {

    private static final int REACH = 3;

    private Shrink() {
    }

    static float @NotNull [][] to(float @NotNull [][] rgba, int width, int height, int toWidth, int toHeight) {
        if (width <= toWidth) {
            float[][] out = new float[4][toWidth * toHeight];
            for (int c = 0; c < 4; c++) {
                for (int i = 0; i < toWidth * toHeight; i++) {
                    out[c][i] = rgba[c][i / toWidth * height / toHeight * width + i % toWidth * width / toWidth];
                }
            }
            return out;
        }
        float[][] weights = weights(width, toWidth);
        float[][] weightsDown = weights(height, toHeight);
        float[] alpha = across(rgba[3], width, height, weights, weightsDown);
        float[][] out = new float[4][];
        out[3] = alpha;
        for (int c = 0; c < 3; c++) {
            // Colours count as much as they can be seen
            float[] seen = new float[width * height];
            for (int i = 0; i < seen.length; i++) {
                seen[i] = rgba[c][i] * rgba[3][i] / 255;
            }
            out[c] = across(seen, width, height, weights, weightsDown);
            for (int i = 0; i < alpha.length; i++) {
                out[c][i] = alpha[i] <= 0 ? 0 : out[c][i] * 255 / alpha[i];
            }
        }
        return out;
    }

    private static float @NotNull [] across(float @NotNull [] dots, int width, int height,
                                            float @NotNull [][] weights, float @NotNull [][] weightsDown) {
        int toWidth = weights.length;
        float[] rows = new float[toWidth * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < toWidth; x++) {
                float sum = 0;
                for (int i = 0; i < width; i++) {
                    sum += dots[y * width + i] * weights[x][i];
                }
                rows[y * toWidth + x] = sum;
            }
        }
        float[] out = new float[toWidth * weightsDown.length];
        for (int y = 0; y < weightsDown.length; y++) {
            for (int x = 0; x < toWidth; x++) {
                for (int i = 0; i < height; i++) {
                    out[y * toWidth + x] += rows[i * toWidth + x] * weightsDown[y][i];
                }
            }
        }
        return out;
    }

    private static float @NotNull [][] weights(int from, int to) {
        double scale = Math.max(1, (double) from / to);
        float[][] weights = new float[to][from];
        for (int i = 0; i < to; i++) {
            double middle = (i + .5) * from / to - .5;
            double sum = 0;
            for (int k = 0; k < from; k++) {
                weights[i][k] = (float) lanczos((k - middle) / scale);
                sum += weights[i][k];
            }
            for (int k = 0; k < from; k++) {
                weights[i][k] /= (float) sum;
            }
        }
        return weights;
    }

    private static double lanczos(double x) {
        if (x == 0) {
            return 1;
        }
        double p = Math.PI * x;
        return Math.abs(x) >= REACH ? 0 : REACH * Math.sin(p) * Math.sin(p / REACH) / (p * p);
    }
}

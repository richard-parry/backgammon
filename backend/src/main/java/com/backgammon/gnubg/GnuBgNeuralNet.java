package com.backgammon.gnubg;

import java.nio.ByteBuffer;

/**
 * Pure-Java feed-forward neural network matching GNU Backgammon's binary weights format
 * and {@code Evaluate()} implementation in {@code lib/neuralnet.c}.
 */
public final class GnuBgNeuralNet {

    private final int inputCount;
    private final int hiddenCount;
    private final int outputCount;
    private final float betaHidden;
    private final float betaOutput;
    private final float[] hiddenWeights;    // input-major: [i * hiddenCount + j]
    private final float[] outputWeights;    // output-major: [o * hiddenCount + j]
    private final float[] hiddenThresholds;
    private final float[] outputThresholds;

    public GnuBgNeuralNet(
            int inputCount,
            int hiddenCount,
            int outputCount,
            float betaHidden,
            float betaOutput,
            float[] hiddenWeights,
            float[] outputWeights,
            float[] hiddenThresholds,
            float[] outputThresholds
    ) {
        this.inputCount = inputCount;
        this.hiddenCount = hiddenCount;
        this.outputCount = outputCount;
        this.betaHidden = betaHidden;
        this.betaOutput = betaOutput;
        this.hiddenWeights = hiddenWeights;
        this.outputWeights = outputWeights;
        this.hiddenThresholds = hiddenThresholds;
        this.outputThresholds = outputThresholds;
    }

    /**
     * Reads one network from a little-endian {@link ByteBuffer} matching {@code NeuralNetLoadBinary}.
     */
    public static GnuBgNeuralNet readBinary(ByteBuffer buffer) {
        int cInput = buffer.getInt();
        int cHidden = buffer.getInt();
        int cOutput = buffer.getInt();
        buffer.getInt(); // dummy
        float rBetaHidden = buffer.getFloat();
        float rBetaOutput = buffer.getFloat();

        if (cInput < 1 || cHidden < 1 || cOutput < 1 || rBetaHidden <= 0.0f || rBetaOutput <= 0.0f) {
            throw new IllegalStateException(
                    "Invalid GNUbg neural net header: in=" + cInput + " hid=" + cHidden + " out=" + cOutput
                            + " bHid=" + rBetaHidden + " bOut=" + rBetaOutput
            );
        }

        float[] hiddenWeights = readFloatArray(buffer, cInput * cHidden);
        float[] outputWeights = readFloatArray(buffer, cHidden * cOutput);
        float[] hiddenThresholds = readFloatArray(buffer, cHidden);
        float[] outputThresholds = readFloatArray(buffer, cOutput);

        return new GnuBgNeuralNet(
                cInput,
                cHidden,
                cOutput,
                rBetaHidden,
                rBetaOutput,
                hiddenWeights,
                outputWeights,
                hiddenThresholds,
                outputThresholds
        );
    }

    private static float[] readFloatArray(ByteBuffer buffer, int count) {
        float[] arr = new float[count];
        for (int i = 0; i < count; i++) {
            arr[i] = buffer.getFloat();
        }
        return arr;
    }

    public float[] evaluate(float[] input) {
        float[] hidden = new float[hiddenCount];
        float[] output = new float[outputCount];
        evaluate(input, hidden, output);
        return output;
    }

    public void evaluate(float[] input, float[] hidden, float[] output) {
        System.arraycopy(hiddenThresholds, 0, hidden, 0, hiddenCount);

        int wOffset = 0;
        for (int i = 0; i < inputCount; i++) {
            float ari = input[i];
            if (ari == 0.0f) {
                wOffset += hiddenCount;
            } else if (ari == 1.0f) {
                for (int j = 0; j < hiddenCount; j++) {
                    hidden[j] += hiddenWeights[wOffset + j];
                }
                wOffset += hiddenCount;
            } else {
                for (int j = 0; j < hiddenCount; j++) {
                    hidden[j] += hiddenWeights[wOffset + j] * ari;
                }
                wOffset += hiddenCount;
            }
        }

        float negBetaHidden = -betaHidden;
        for (int j = 0; j < hiddenCount; j++) {
            hidden[j] = sigmoid(negBetaHidden * hidden[j]);
        }

        int oOffset = 0;
        float negBetaOutput = -betaOutput;
        for (int o = 0; o < outputCount; o++) {
            float r = outputThresholds[o];
            for (int j = 0; j < hiddenCount; j++) {
                r += hidden[j] * outputWeights[oOffset + j];
            }
            oOffset += hiddenCount;
            output[o] = sigmoid(negBetaOutput * r);
        }
    }

    public static float sigmoid(float x) {
        if (x > 40.0f) {
            return 0.0f;
        }
        if (x < -40.0f) {
            return 1.0f;
        }
        return (float) (1.0 / (1.0 + Math.exp(x)));
    }

    public int getInputCount() {
        return inputCount;
    }

    public int getHiddenCount() {
        return hiddenCount;
    }

    public int getOutputCount() {
        return outputCount;
    }
}

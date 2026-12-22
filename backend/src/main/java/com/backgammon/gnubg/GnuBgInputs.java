package com.backgammon.gnubg;

import java.util.Arrays;

/**
 * Exact pure-Java port of GNU Backgammon's neural network input feature extraction
 * from {@code lib/inputs.c} and {@code eval.c}.
 */
public final class GnuBgInputs {

    public static final int NUM_OUTPUTS = 5;
    public static final int OUTPUT_WIN = 0;
    public static final int OUTPUT_WINGAMMON = 1;
    public static final int OUTPUT_WINBACKGAMMON = 2;
    public static final int OUTPUT_LOSEGAMMON = 3;
    public static final int OUTPUT_LOSEBACKGAMMON = 4;

    public static final int MINPPERPOINT = 4;
    public static final int MORE_INPUTS = 25;
    public static final int NUM_INPUTS = (25 * MINPPERPOINT + MORE_INPUTS) * 2; // 250
    public static final int NUM_PRUNING_INPUTS = 25 * MINPPERPOINT * 2;           // 200

    private static final int RI_OFF = 92;
    private static final int RI_NCROSS = 92 + 14;
    private static final int HALF_RACE_INPUTS = RI_NCROSS + 1;                    // 107
    public static final int NUM_RACE_INPUTS = HALF_RACE_INPUTS * 2;               // 214

    // Contact / crashed extra input offsets (MORE_INPUTS = 25)
    private static final int I_OFF1 = 0;
    private static final int I_BREAK_CONTACT = 3;
    private static final int I_BACK_CHEQUER = 4;
    private static final int I_BACK_ANCHOR = 5;
    private static final int I_FORWARD_ANCHOR = 6;
    private static final int I_PIPLOSS = 7;
    private static final int I_P1 = 8;
    private static final int I_P2 = 9;
    private static final int I_BACKESCAPES = 10;
    private static final int I_ACONTAIN = 11;
    private static final int I_ACONTAIN2 = 12;
    private static final int I_CONTAIN = 13;
    private static final int I_CONTAIN2 = 14;
    private static final int I_MOBILITY = 15;
    private static final int I_MOMENT2 = 16;
    private static final int I_ENTER = 17;
    private static final int I_ENTER2 = 18;
    private static final int I_TIMING = 19;
    private static final int I_BACKBONE = 20;
    private static final int I_BACKG = 21;
    private static final int I_BACKG1 = 22;
    private static final int I_FREEPIP = 23;
    private static final int I_BACKRESCAPES = 24;

    private static final float[][] INPVEC = {
            {0.0f, 0.0f, 0.0f, 0.0f},
            {1.0f, 0.0f, 0.0f, 0.0f},
            {0.0f, 1.0f, 0.0f, 0.0f},
            {0.0f, 0.0f, 1.0f, 0.0f},
            {0.0f, 0.0f, 1.0f, 0.5f},
            {0.0f, 0.0f, 1.0f, 1.0f},
            {0.0f, 0.0f, 1.0f, 1.5f},
            {0.0f, 0.0f, 1.0f, 2.0f},
            {0.0f, 0.0f, 1.0f, 2.5f},
            {0.0f, 0.0f, 1.0f, 3.0f},
            {0.0f, 0.0f, 1.0f, 3.5f},
            {0.0f, 0.0f, 1.0f, 4.0f},
            {0.0f, 0.0f, 1.0f, 4.5f},
            {0.0f, 0.0f, 1.0f, 5.0f},
            {0.0f, 0.0f, 1.0f, 5.5f},
            {0.0f, 0.0f, 1.0f, 6.0f}
    };

    private static final float[][] INPVECB = {
            {0.0f, 0.0f, 0.0f, 0.0f},
            {1.0f, 0.0f, 0.0f, 0.0f},
            {1.0f, 1.0f, 0.0f, 0.0f},
            {1.0f, 1.0f, 1.0f, 0.0f},
            {1.0f, 1.0f, 1.0f, 0.5f},
            {1.0f, 1.0f, 1.0f, 1.0f},
            {1.0f, 1.0f, 1.0f, 1.5f},
            {1.0f, 1.0f, 1.0f, 2.0f},
            {1.0f, 1.0f, 1.0f, 2.5f},
            {1.0f, 1.0f, 1.0f, 3.0f},
            {1.0f, 1.0f, 1.0f, 3.5f},
            {1.0f, 1.0f, 1.0f, 4.0f},
            {1.0f, 1.0f, 1.0f, 4.5f},
            {1.0f, 1.0f, 1.0f, 5.0f},
            {1.0f, 1.0f, 1.0f, 5.5f},
            {1.0f, 1.0f, 1.0f, 6.0f}
    };

    private static final int[] AN_POINT = {0, 0, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1};
    private static final int[] AN_ESCAPES = new int[0x1000];
    private static final int[] AN_ESCAPES_1 = new int[0x1000];

    private static final int[][] AAN_COMBINATION = {
            {0, -1, -1, -1, -1},    /*  1 */
            {1, 2, -1, -1, -1},     /*  2 */
            {3, 4, 5, -1, -1},      /*  3 */
            {6, 7, 8, 9, -1},       /*  4 */
            {10, 11, 12, -1, -1},   /*  5 */
            {13, 14, 15, 16, 17},   /*  6 */
            {18, 19, 20, -1, -1},   /*  7 */
            {21, 22, 23, 24, -1},   /*  8 */
            {25, 26, 27, -1, -1},   /*  9 */
            {28, 29, -1, -1, -1},   /* 10 */
            {30, -1, -1, -1, -1},   /* 11 */
            {31, 32, 33, -1, -1},   /* 12 */
            {-1, -1, -1, -1, -1},   /* 13 */
            {-1, -1, -1, -1, -1},   /* 14 */
            {34, -1, -1, -1, -1},   /* 15 */
            {35, -1, -1, -1, -1},   /* 16 */
            {-1, -1, -1, -1, -1},   /* 17 */
            {36, -1, -1, -1, -1},   /* 18 */
            {-1, -1, -1, -1, -1},   /* 19 */
            {37, -1, -1, -1, -1},   /* 20 */
            {-1, -1, -1, -1, -1},   /* 21 */
            {-1, -1, -1, -1, -1},   /* 22 */
            {-1, -1, -1, -1, -1},   /* 23 */
            {38, -1, -1, -1, -1}    /* 24 */
    };

    private record Inter(boolean fAll, int i0, int i1, int i2, int nFaces, int nPips) {
        int intermediate(int idx) {
            return switch (idx) {
                case 0 -> i0;
                case 1 -> i1;
                case 2 -> i2;
                default -> 0;
            };
        }
    }

    private static final Inter[] A_INTERMEDIATE = {
            new Inter(true,  0, 0, 0, 1, 1),    /*  0: 1x hits 1 */
            new Inter(true,  0, 0, 0, 1, 2),    /*  1: 2x hits 2 */
            new Inter(true,  1, 0, 0, 2, 2),    /*  2: 11 hits 2 */
            new Inter(true,  0, 0, 0, 1, 3),    /*  3: 3x hits 3 */
            new Inter(false, 1, 2, 0, 2, 3),    /*  4: 21 hits 3 */
            new Inter(true,  1, 2, 0, 3, 3),    /*  5: 11 hits 3 */
            new Inter(true,  0, 0, 0, 1, 4),    /*  6: 4x hits 4 */
            new Inter(false, 1, 3, 0, 2, 4),    /*  7: 31 hits 4 */
            new Inter(true,  2, 0, 0, 2, 4),    /*  8: 22 hits 4 */
            new Inter(true,  1, 2, 3, 4, 4),    /*  9: 11 hits 4 */
            new Inter(true,  0, 0, 0, 1, 5),    /* 10: 5x hits 5 */
            new Inter(false, 1, 4, 0, 2, 5),    /* 11: 41 hits 5 */
            new Inter(false, 2, 3, 0, 2, 5),    /* 12: 32 hits 5 */
            new Inter(true,  0, 0, 0, 1, 6),    /* 13: 6x hits 6 */
            new Inter(false, 1, 5, 0, 2, 6),    /* 14: 51 hits 6 */
            new Inter(false, 2, 4, 0, 2, 6),    /* 15: 42 hits 6 */
            new Inter(true,  3, 0, 0, 2, 6),    /* 16: 33 hits 6 */
            new Inter(true,  2, 4, 0, 3, 6),    /* 17: 22 hits 6 */
            new Inter(false, 1, 6, 0, 2, 7),    /* 18: 61 hits 7 */
            new Inter(false, 2, 5, 0, 2, 7),    /* 19: 52 hits 7 */
            new Inter(false, 3, 4, 0, 2, 7),    /* 20: 43 hits 7 */
            new Inter(false, 2, 6, 0, 2, 8),    /* 21: 62 hits 8 */
            new Inter(false, 3, 5, 0, 2, 8),    /* 22: 53 hits 8 */
            new Inter(true,  4, 0, 0, 2, 8),    /* 23: 44 hits 8 */
            new Inter(true,  2, 4, 6, 4, 8),    /* 24: 22 hits 8 */
            new Inter(false, 3, 6, 0, 2, 9),    /* 25: 63 hits 9 */
            new Inter(false, 4, 5, 0, 2, 9),    /* 26: 54 hits 9 */
            new Inter(true,  3, 6, 0, 3, 9),    /* 27: 33 hits 9 */
            new Inter(false, 4, 6, 0, 2, 10),   /* 28: 64 hits 10 */
            new Inter(true,  5, 0, 0, 2, 10),   /* 29: 55 hits 10 */
            new Inter(false, 5, 6, 0, 2, 11),   /* 30: 65 hits 11 */
            new Inter(true,  6, 0, 0, 2, 12),   /* 31: 66 hits 12 */
            new Inter(true,  4, 8, 0, 3, 12),   /* 32: 44 hits 12 */
            new Inter(true,  3, 6, 9, 4, 12),   /* 33: 33 hits 12 */
            new Inter(true,  5, 10, 0, 3, 15),  /* 34: 55 hits 15 */
            new Inter(true,  4, 8, 12, 4, 16),  /* 35: 44 hits 16 */
            new Inter(true,  6, 12, 0, 3, 18),  /* 36: 66 hits 18 */
            new Inter(true,  5, 10, 15, 4, 20), /* 37: 55 hits 20 */
            new Inter(true,  6, 12, 18, 4, 24)  /* 38: 66 hits 24 */
    };

    private static final int[][] AA_ROLL = {
            {0, 2, 5, 9},       /* 11 */
            {1, 8, 17, 24},     /* 22 */
            {3, 16, 27, 33},    /* 33 */
            {6, 23, 32, 35},    /* 44 */
            {10, 29, 34, 37},   /* 55 */
            {13, 31, 36, 38},   /* 66 */
            {0, 1, 4, -1},      /* 21 */
            {0, 3, 7, -1},      /* 31 */
            {1, 3, 12, -1},     /* 32 */
            {0, 6, 11, -1},     /* 41 */
            {1, 6, 15, -1},     /* 42 */
            {3, 6, 20, -1},     /* 43 */
            {0, 10, 14, -1},    /* 51 */
            {1, 10, 19, -1},    /* 52 */
            {3, 10, 22, -1},    /* 53 */
            {6, 10, 26, -1},    /* 54 */
            {0, 13, 18, -1},    /* 61 */
            {1, 13, 21, -1},    /* 62 */
            {3, 13, 25, -1},    /* 63 */
            {6, 13, 28, -1},    /* 64 */
            {10, 13, 30, -1}    /* 65 */
    };

    static {
        computeTable0();
        computeTable1();
    }

    private GnuBgInputs() {
    }

    private static void computeTable0() {
        for (int i = 0; i < 0x1000; i++) {
            int c = 0;
            for (int n0 = 0; n0 <= 5; n0++) {
                for (int n1 = 0; n1 <= n0; n1++) {
                    if ((i & (1 << (n0 + n1 + 1))) == 0 && !((i & (1 << n0)) != 0 && (i & (1 << n1)) != 0)) {
                        c += (n0 == n1) ? 1 : 2;
                    }
                }
            }
            AN_ESCAPES[i] = c;
        }
    }

    private static void computeTable1() {
        AN_ESCAPES_1[0] = 0;
        for (int i = 1; i < 0x1000; i++) {
            int c = 0;
            int low = 0;
            while ((i & (1 << low)) == 0) {
                low++;
            }
            for (int n0 = 0; n0 <= 5; n0++) {
                for (int n1 = 0; n1 <= n0; n1++) {
                    if ((n0 + n1 + 1 > low)
                            && (i & (1 << (n0 + n1 + 1))) == 0
                            && !((i & (1 << n0)) != 0 && (i & (1 << n1)) != 0)) {
                        c += (n0 == n1) ? 1 : 2;
                    }
                }
            }
            AN_ESCAPES_1[i] = c;
        }
    }

    private static int escapes(int[] anBoard, int n) {
        int af = 0;
        int m = Math.min(n, 12);
        for (int i = 0; i < m; i++) {
            af |= (AN_POINT[anBoard[24 + i - n]] << i);
        }
        return AN_ESCAPES[af];
    }

    private static int escapes1(int[] anBoard, int n) {
        int af = 0;
        int m = Math.min(n, 12);
        for (int i = 0; i < m; i++) {
            af |= (AN_POINT[anBoard[24 + i - n]] << i);
        }
        return AN_ESCAPES_1[af];
    }

    private static int msb32(int n) {
        return 31 - Integer.numberOfLeadingZeros(n);
    }

    public static void baseInputs(int[][] anBoard, float[] arInput) {
        for (int j = 0; j < 2; j++) {
            int base = j * 25 * 4;
            int[] board = anBoard[j];

            for (int i = 0; i < 24; i++) {
                float[] v = INPVEC[board[i]];
                int idx = base + i * 4;
                arInput[idx] = v[0];
                arInput[idx + 1] = v[1];
                arInput[idx + 2] = v[2];
                arInput[idx + 3] = v[3];
            }

            float[] vb = INPVECB[board[24]];
            int barIdx = base + 24 * 4;
            arInput[barIdx] = vb[0];
            arInput[barIdx + 1] = vb[1];
            arInput[barIdx + 2] = vb[2];
            arInput[barIdx + 3] = vb[3];
        }
    }

    public static void calculateRaceInputs(int[][] anBoard, float[] inputs) {
        Arrays.fill(inputs, 0.0f);
        for (int side = 0; side < 2; side++) {
            int[] board = anBoard[side];
            int base = side * HALF_RACE_INPUTS;
            int menOff = 15;

            for (int i = 0; i < 23; i++) {
                int nc = board[i];
                int k = base + i * 4;
                menOff -= nc;

                inputs[k] = (nc == 1) ? 1.0f : 0.0f;
                inputs[k + 1] = (nc == 2) ? 1.0f : 0.0f;
                inputs[k + 2] = (nc >= 3) ? 1.0f : 0.0f;
                inputs[k + 3] = (nc > 3) ? (nc - 3) / 2.0f : 0.0f;
            }

            for (int k = 0; k < 14; k++) {
                inputs[base + RI_OFF + k] = (menOff == (k + 1)) ? 1.0f : 0.0f;
            }

            int nCross = 0;
            for (int k = 1; k < 4; k++) {
                for (int i = 6 * k; i < 6 * k + 6; i++) {
                    int nc = board[i];
                    if (nc > 0) {
                        nCross += nc * k;
                    }
                }
            }
            inputs[base + RI_NCROSS] = nCross / 10.0f;
        }
    }

    public static void calculateContactInputs(int[][] anBoard, float[] arInput) {
        baseInputs(anBoard, arInput);

        int b1 = MINPPERPOINT * 25 * 2;
        // CRITICAL: GNU Backgammon intentionally preserves the swapped sides bug from training (eval.c line 1540)
        menOffNonCrashed(anBoard[0], arInput, b1 + I_OFF1);
        calculateHalfInputs(anBoard[1], anBoard[0], arInput, b1);

        int b2 = b1 + MORE_INPUTS;
        menOffNonCrashed(anBoard[1], arInput, b2 + I_OFF1);
        calculateHalfInputs(anBoard[0], anBoard[1], arInput, b2);
    }

    public static void calculateCrashedInputs(int[][] anBoard, float[] arInput) {
        baseInputs(anBoard, arInput);

        int b1 = MINPPERPOINT * 25 * 2;
        menOffAll(anBoard[1], arInput, b1 + I_OFF1);
        calculateHalfInputs(anBoard[1], anBoard[0], arInput, b1);

        int b2 = b1 + MORE_INPUTS;
        menOffAll(anBoard[0], arInput, b2 + I_OFF1);
        calculateHalfInputs(anBoard[0], anBoard[1], arInput, b2);
    }

    private static void menOffAll(int[] board, float[] afInput, int offset) {
        int menOff = 15;
        for (int i = 0; i < 25; i++) {
            menOff -= board[i];
        }
        if (menOff <= 5) {
            afInput[offset] = menOff > 0 ? menOff / 5.0f : 0.0f;
            afInput[offset + 1] = 0.0f;
            afInput[offset + 2] = 0.0f;
        } else if (menOff <= 10) {
            afInput[offset] = 1.0f;
            afInput[offset + 1] = (menOff - 5) / 5.0f;
            afInput[offset + 2] = 0.0f;
        } else {
            afInput[offset] = 1.0f;
            afInput[offset + 1] = 1.0f;
            afInput[offset + 2] = (menOff - 10) / 5.0f;
        }
    }

    private static void menOffNonCrashed(int[] board, float[] afInput, int offset) {
        int menOff = 15;
        for (int i = 0; i < 25; i++) {
            menOff -= board[i];
        }
        if (menOff <= 2) {
            afInput[offset] = menOff > 0 ? menOff / 3.0f : 0.0f;
            afInput[offset + 1] = 0.0f;
            afInput[offset + 2] = 0.0f;
        } else if (menOff <= 5) {
            afInput[offset] = 1.0f;
            afInput[offset + 1] = (menOff - 3) / 3.0f;
            afInput[offset + 2] = 0.0f;
        } else {
            afInput[offset] = 1.0f;
            afInput[offset + 1] = 1.0f;
            afInput[offset + 2] = (menOff - 6) / 3.0f;
        }
    }

    private static void calculateHalfInputs(int[] anBoard, int[] anBoardOpp, float[] afInput, int offset) {
        int i, j, k, l, nOppBack, n, nBoard;
        int[] aHit = new int[39];
        int[] rollChequers = new int[21];
        int[] rollPips = new int[21];

        for (nOppBack = 24; nOppBack >= 0; --nOppBack) {
            if (anBoardOpp[nOppBack] > 0) {
                break;
            }
        }
        nOppBack = 23 - nOppBack;

        n = 0;
        for (i = Math.max(0, nOppBack + 1); i < 25; i++) {
            if (anBoard[i] > 0) {
                n += (i + 1 - nOppBack) * anBoard[i];
            }
        }
        afInput[offset + I_BREAK_CONTACT] = n / (15.0f + 152.0f);

        int p = 0;
        for (i = 0; i < nOppBack; i++) {
            if (anBoard[i] > 0) {
                p += (i + 1) * anBoard[i];
            }
        }
        afInput[offset + I_FREEPIP] = p / 100.0f;

        {
            int t = 0;
            int no = 0;
            int m = Math.max(nOppBack, 11);

            t += 24 * anBoard[24];
            no += anBoard[24];

            for (i = 23; i > m; --i) {
                if (anBoard[i] > 0 && anBoard[i] != 2) {
                    int cnt = (anBoard[i] > 2) ? (anBoard[i] - 2) : 1;
                    no += cnt;
                    t += i * cnt;
                }
            }

            for (; i >= 6; --i) {
                if (anBoard[i] > 0) {
                    int cnt = anBoard[i];
                    no += cnt;
                    t += i * cnt;
                }
            }

            for (i = 5; i >= 0; --i) {
                if (anBoard[i] > 2) {
                    t += i * (anBoard[i] - 2);
                    no += (anBoard[i] - 2);
                } else if (anBoard[i] < 2) {
                    int need = 2 - anBoard[i];
                    if (no >= need) {
                        t -= i * need;
                        no -= need;
                    }
                }
            }

            if (t < 0) {
                t = 0;
            }
            afInput[offset + I_TIMING] = t / 100.0f;
        }

        // Back chequer, back anchor, forward anchor
        {
            int nBack;
            for (nBack = 24; nBack >= 0; --nBack) {
                if (anBoard[nBack] > 0) {
                    break;
                }
            }
            afInput[offset + I_BACK_CHEQUER] = nBack / 24.0f;

            for (i = (nBack == 24) ? 23 : nBack; i >= 0; --i) {
                if (anBoard[i] >= 2) {
                    break;
                }
            }
            afInput[offset + I_BACK_ANCHOR] = i / 24.0f;

            n = 0;
            for (j = 18; j <= i; ++j) {
                if (anBoard[j] >= 2) {
                    n = 24 - j;
                    break;
                }
            }
            if (n == 0) {
                for (j = 17; j >= 12; --j) {
                    if (anBoard[j] >= 2) {
                        n = 24 - j;
                        break;
                    }
                }
            }
            afInput[offset + I_FORWARD_ANCHOR] = (n == 0) ? 2.0f : n / 6.0f;
        }

        // Piploss, P1, P2
        nBoard = 0;
        for (i = 0; i < 6; i++) {
            if (anBoard[i] > 0) {
                nBoard++;
            }
        }

        for (i = (nBoard > 2) ? 23 : 21; i >= 0; i--) {
            if (anBoardOpp[i] == 1) {
                for (j = 24 - i; j < 25; j++) {
                    if (anBoard[j] > 0 && !(j < 6 && anBoard[j] == 2)) {
                        int dist = j - 24 + i;
                        if (dist < 0 || dist >= 24) {
                            continue;
                        }
                        for (n = 0; n < 5; n++) {
                            int comb = AAN_COMBINATION[dist][n];
                            if (comb == -1) {
                                break;
                            }
                            Inter pi = A_INTERMEDIATE[comb];
                            boolean blocked = false;
                            if (pi.fAll) {
                                if (pi.nFaces > 1) {
                                    for (k = 0; k < 3; k++) {
                                        int inter = pi.intermediate(k);
                                        if (inter <= 0) {
                                            break;
                                        }
                                        if (anBoardOpp[i - inter] > 1) {
                                            blocked = true;
                                            break;
                                        }
                                    }
                                }
                            } else {
                                if (anBoardOpp[i - pi.i0] > 1 && anBoardOpp[i - pi.i1] > 1) {
                                    blocked = true;
                                }
                            }
                            if (!blocked) {
                                aHit[comb] |= (1 << j);
                            }
                        }
                    }
                }
            }
        }

        if (anBoard[24] == 0) {
            for (i = 0; i < 21; i++) {
                n = -1;
                for (j = 0; j < 4; j++) {
                    int r = AA_ROLL[i][j];
                    if (r < 0) {
                        break;
                    }
                    if (aHit[r] == 0) {
                        continue;
                    }
                    Inter pi = A_INTERMEDIATE[r];
                    if (pi.nFaces == 1) {
                        k = msb32(aHit[r]);
                        if (n != k || anBoard[k] > 1) {
                            rollChequers[i]++;
                        }
                        n = k;
                        if (k - pi.nPips + 1 > rollPips[i]) {
                            rollPips[i] = k - pi.nPips + 1;
                        }
                        if (AA_ROLL[i][3] >= 0 && (aHit[r] & ~(1 << k)) != 0) {
                            rollChequers[i]++;
                        }
                    } else {
                        if (rollChequers[i] == 0) {
                            rollChequers[i] = 1;
                        }
                        k = msb32(aHit[r]);
                        if (k - pi.nPips + 1 > rollPips[i]) {
                            rollPips[i] = k - pi.nPips + 1;
                        }
                        for (l = 0; l < 3; l++) {
                            int inter = pi.intermediate(l);
                            if (inter <= 0) {
                                break;
                            }
                            int idx = 23 - k + inter;
                            if (idx >= 0 && idx < 25 && anBoardOpp[idx] == 1) {
                                rollChequers[i]++;
                                break;
                            }
                        }
                    }
                }
            }
        } else if (anBoard[24] == 1) {
            for (i = 0; i < 21; i++) {
                n = 0;
                for (j = 0; j < 4; j++) {
                    int r = AA_ROLL[i][j];
                    if (r < 0) {
                        break;
                    }
                    if (aHit[r] == 0) {
                        continue;
                    }
                    Inter pi = A_INTERMEDIATE[r];
                    if (pi.nFaces == 1) {
                        for (k = msb32(aHit[r]); k > 0; k--) {
                            if ((aHit[r] & (1 << k)) != 0) {
                                if (n != 0 && k != 24) {
                                    break;
                                }
                                if (k != 24) {
                                    int other = AA_ROLL[i][1 - j];
                                    int npip = A_INTERMEDIATE[other].nPips;
                                    if (anBoardOpp[npip - 1] > 1) {
                                        break;
                                    }
                                    n = 1;
                                }
                                rollChequers[i]++;
                                if (k - pi.nPips + 1 > rollPips[i]) {
                                    rollPips[i] = k - pi.nPips + 1;
                                }
                            }
                        }
                    } else {
                        if ((aHit[r] & (1 << 24)) == 0) {
                            continue;
                        }
                        if (rollChequers[i] == 0) {
                            rollChequers[i] = 1;
                        }
                        if (25 - pi.nPips > rollPips[i]) {
                            rollPips[i] = 25 - pi.nPips;
                        }
                        for (k = 0; k < 3; k++) {
                            int inter = pi.intermediate(k);
                            if (inter <= 0) {
                                break;
                            }
                            int idx = inter + 1;
                            if (idx >= 0 && idx < 25 && anBoardOpp[idx] == 1) {
                                rollChequers[i]++;
                                break;
                            }
                        }
                    }
                }
            }
        } else {
            for (i = 0; i < 21; i++) {
                for (j = 0; j < 2; j++) {
                    int r = AA_ROLL[i][j];
                    if ((aHit[r] & (1 << 24)) == 0) {
                        continue;
                    }
                    Inter pi = A_INTERMEDIATE[r];
                    if (pi.nFaces != 1) {
                        continue;
                    }
                    rollChequers[i]++;
                    if (25 - pi.nPips > rollPips[i]) {
                        rollPips[i] = 25 - pi.nPips;
                    }
                }
            }
        }

        {
            int np = 0;
            int n1 = 0;
            int n2 = 0;
            for (i = 0; i < 21; i++) {
                int w = AA_ROLL[i][3] > 0 ? 1 : 2;
                int nc = rollChequers[i];
                np += rollPips[i] * w;
                if (nc > 0) {
                    n1 += w;
                    if (nc > 1) {
                        n2 += w;
                    }
                }
            }
            afInput[offset + I_PIPLOSS] = np / (12.0f * 36.0f);
            afInput[offset + I_P1] = n1 / 36.0f;
            afInput[offset + I_P2] = n2 / 36.0f;
        }

        afInput[offset + I_BACKESCAPES] = escapes(anBoard, 23 - nOppBack) / 36.0f;
        afInput[offset + I_BACKRESCAPES] = escapes1(anBoard, 23 - nOppBack) / 36.0f;

        for (n = 36, i = 15; i < 24 - nOppBack; i++) {
            int e = escapes(anBoard, i);
            if (e < n) {
                n = e;
            }
        }
        afInput[offset + I_ACONTAIN] = (36 - n) / 36.0f;
        afInput[offset + I_ACONTAIN2] = afInput[offset + I_ACONTAIN] * afInput[offset + I_ACONTAIN];

        if (nOppBack < 0) {
            i = 15;
            n = 36;
        }
        for (; i < 24; i++) {
            int e = escapes(anBoard, i);
            if (e < n) {
                n = e;
            }
        }
        afInput[offset + I_CONTAIN] = (36 - n) / 36.0f;
        afInput[offset + I_CONTAIN2] = afInput[offset + I_CONTAIN] * afInput[offset + I_CONTAIN];

        n = 0;
        for (i = 6; i < 25; i++) {
            if (anBoard[i] > 0) {
                n += (i - 5) * anBoard[i] * escapes(anBoardOpp, i);
            }
        }
        afInput[offset + I_MOBILITY] = n / 3600.0f;

        j = 0;
        n = 0;
        for (i = 0; i < 25; i++) {
            int ni = anBoard[i];
            if (ni > 0) {
                j += ni;
                n += i * ni;
            }
        }
        if (j > 0) {
            n = (n + j - 1) / j;
        }

        j = 0;
        k = 0;
        for (i = n + 1; i < 25; i++) {
            int ni = anBoard[i];
            if (ni > 0) {
                j += ni;
                k += ni * (i - n) * (i - n);
            }
        }
        if (j > 0) {
            k = (k + j - 1) / j;
        }
        afInput[offset + I_MOMENT2] = k / 400.0f;

        if (anBoard[24] > 0) {
            int loss = 0;
            boolean two = anBoard[24] > 1;
            for (i = 0; i < 6; ++i) {
                if (anBoardOpp[i] > 1) {
                    loss += 4 * (i + 1);
                    for (j = i + 1; j < 6; ++j) {
                        if (anBoardOpp[j] > 1) {
                            loss += 2 * (i + j + 2);
                        } else if (two) {
                            loss += 2 * (i + 1);
                        }
                    }
                } else if (two) {
                    for (j = i + 1; j < 6; ++j) {
                        if (anBoardOpp[j] > 1) {
                            loss += 2 * (j + 1);
                        }
                    }
                }
            }
            afInput[offset + I_ENTER] = loss / (36.0f * (49.0f / 6.0f));
        } else {
            afInput[offset + I_ENTER] = 0.0f;
        }

        n = 0;
        for (i = 0; i < 6; i++) {
            if (anBoardOpp[i] > 1) {
                n++;
            }
        }
        afInput[offset + I_ENTER2] = (36 - (n - 6) * (n - 6)) / 36.0f;

        // Backbone
        {
            int pa = -1;
            int w = 0;
            int tot = 0;
            for (int np = 23; np > 0; --np) {
                if (anBoard[np] >= 2) {
                    if (pa == -1) {
                        pa = np;
                        continue;
                    }
                    int d = pa - np;
                    int c = 0;
                    if (d <= 6) {
                        c = 11;
                    } else if (d <= 11) {
                        c = 13 - d;
                    }
                    w += c * anBoard[pa];
                    tot += anBoard[pa];
                }
            }
            afInput[offset + I_BACKBONE] = tot > 0 ? 1.0f - (w / (tot * 11.0f)) : 0.0f;
        }

        // Backgame indicators
        {
            int nAc = 0;
            for (i = 18; i < 24; ++i) {
                if (anBoard[i] > 1) {
                    nAc++;
                }
            }
            afInput[offset + I_BACKG] = 0.0f;
            afInput[offset + I_BACKG1] = 0.0f;
            if (nAc >= 1) {
                int tot = 0;
                for (i = 18; i < 25; ++i) {
                    tot += anBoard[i];
                }
                if (nAc > 1) {
                    afInput[offset + I_BACKG] = (tot - 3) / 4.0f;
                } else {
                    afInput[offset + I_BACKG1] = tot / 8.0f;
                }
            }
        }
    }
}

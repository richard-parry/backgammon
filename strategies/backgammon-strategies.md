# Backgammon Strategies Reference

This document summarizes the curated backgammon strategy dataset stored at
[`backend/src/main/resources/strategies/backgammon-strategies.json`](../backend/src/main/resources/strategies/backgammon-strategies.json)
and used by the backend CPU opponent.

## Sources

- **GNU Backgammon (GnuBG)** — opening rollouts and prime/blot evaluation principles
- **Backgammon Galore (`bkgm.com`)** — opening replies and classical strategy articles
- **Kit Woolsey** — *The Five Game Plans*
- **Tom Keith** — *The Keith Count* race and bear-off wastage formula

## Notation

Opening book moves use canonical **1–24 point notation** from the moving player's perspective:
- **24-point** = furthest back checker point (opponent's 1-point)
- **13-point** = midpoint
- **7-point** = bar point
- **5-point** = golden point
- **1–6 points** = own home board

Board index conversions inside the engine:
- **WHITE** moves `23 → 0`: `canonical = index + 1`
- **BLACK** moves `0 → 23`: `canonical = 24 - index`

## Opening Book

### Non-Double Opening Rolls (15)

| Roll | Primary Play | Alternatives | Name | Plan |
| :--- | :--- | :--- | :--- | :--- |
| **3-1** | `8/5 6/5` | — | Make the Golden 5-Point | Priming |
| **6-1** | `13/7 8/7` | — | Make the Bar 7-Point | Priming |
| **4-2** | `8/4 6/4` | — | Make the 4-Point | Priming |
| **5-3** | `8/3 6/3` | — | Make the 3-Point | Blitz |
| **6-5** | `24/18 18/13` | — | Lover's Leap Runner | Running |
| **6-4** | `24/18 13/9` | `8/2 6/2`, `24/18 18/14` | Split & Advance | Running |
| **6-3** | `24/18 13/10` | `24/18 18/15` | Split to Bar & Builder | Holding |
| **6-2** | `24/18 13/11` | `24/18 18/16` | Split & Step Down | Holding |
| **5-4** | `24/20 13/8` | `13/8 13/9` | Split to 20-Point & Builder | Holding |
| **5-2** | `24/22 13/8` | `13/8 13/11` | Split to 22-Point & Builder | Holding |
| **5-1** | `24/23 13/8` | `13/8 6/5` | Split Back & Bring Builder | Priming |
| **4-3** | `24/20 13/10` | `13/9 13/10`, `24/21 13/9` | Advanced Split & Builder | Holding |
| **4-1** | `24/23 13/9` | `13/9 6/5` | Split & Builder | Priming |
| **3-2** | `24/21 13/11` | `24/22 13/10`, `13/10 13/11` | Split to 21-Point & Builder | Holding |
| **2-1** | `13/11 6/5` | `24/23 13/11` | Slot the 5-Point | Priming |

### Opening Doubles (6)

| Roll | Primary Play | Alternatives | Name | Plan |
| :--- | :--- | :--- | :--- | :--- |
| **6-6** | `24/18(2) 13/7(2)` | — | Make Both Bar Points | Priming |
| **5-5** | `13/8(2) 8/3(2)` | — | Make the 3-Point | Blitz |
| **4-4** | `24/20(2) 13/9(2)` | — | Make 20-Point Anchor & 9-Point | Holding |
| **3-3** | `8/5(2) 6/3(2)` | `24/21(2) 13/10(2)` | Make 5-Point & 3-Point | Blitz |
| **2-2** | `6/4(2) 13/11(2)` | `24/22(2) 13/11(2)` | Make 4-Point & 11-Point | Priming |
| **1-1** | `8/7(2) 6/5(2)` | — | Make Bar & Golden 5-Point | Priming |

## The Five Game Plans

1. **Running Game (`RUNNING`)** — Activated when contact is broken or leading the race by 12+ pips. Favors pip lead, Keith Count wastage minimization, escaped back checkers, and bearing off.
2. **Priming Game (`PRIMING`)** — Activated with a 4-prime (or 3-prime trapping opposing checkers) and as the default middle-game plan. Favors consecutive blocked points, the golden 5-point, and the bar 7-point.
3. **Blitz Attack (`BLITZ`)** — Activated when attacking checkers on the bar with 3+ home points, or 4+ home points facing multiple blots. Favors opponent bar count and closing home-board points.
4. **Holding Game (`HOLDING`)** — Activated when holding an anchor in the opponent's home board while trailing by 5+ pips. Favors anchor retention and minimizing blot exposure.
5. **Back Game (`BACK_GAME`)** — Activated when holding 2+ anchors in the opponent's home board while trailing by 15+ pips. Strongly values anchors and home-board strength over raw pip deficit.

## Keith Count (Race & Bear-Off Formula)

For non-contact races and bearing off:
1. Start with the raw **pip count** (sum of distance-to-bear-off for all remaining checkers).
2. Add structural wastage penalties:
   - `+2` pips for each checker beyond `1` on the **1-point**
   - `+1` pip for each checker beyond `1` on the **2-point**
   - `+1` pip for each checker beyond `3` on the **3-point**
   - `+1` pip for each empty gap on the **4-, 5-, or 6-point**

## Heuristic Evaluation Factors

- **Pip lead** (`opponentPips - ownPips`)
- **Keith Count wastage penalty**
- **Blot exposure** (exact 36-roll hit probability including bar entry, direct, indirect, and doubles shots, weighted by distance and opponent home-board strength)
- **Made points & home-board points** (special bonuses for the golden 5-point and bar 7-point)
- **Prime strength** (quadratic bonus for 3–6 consecutive points, amplified when opponent checkers are trapped behind)
- **Bar pressure** (opponent on bar scaled by own closed home points; heavy penalty for own checkers on bar)
- **Anchors** (made points in opponent's home board, points `19–24`)
- **Borne-off progress**, **over-stacking penalty**, and **escaped back checkers**

## CPU Difficulty Levels

| Level | Opening Book | Dynamic Plans | Keith Count | Exact Hit Odds | Lookahead | Noise |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Beginner** | Off (0%) | Off | Off | Off | 1-ply | `18.0` |
| **Intermediate** | 65% | On | Off | On | 1-ply | `4.5` |
| **Advanced** | 100% | On | On | On | 1-ply | `0.8` |
| **Expert** | 100% | On | On | On | 2-ply expectiminimax (top 8) | `0.0` |

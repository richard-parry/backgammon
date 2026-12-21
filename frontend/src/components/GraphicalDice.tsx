import React, { useEffect, useState } from 'react';
import { Player } from '../types/game';

interface GraphicalDiceProps {
  dice: number[];
  remainingDice: number[];
  diceOwner: Player | null;
  rollAnimKey: number;
  isTurnActive: boolean;
}

// 3x3 grid cell indices (0..8) that display a pip for each die face 1..6
const PIP_LAYOUTS: Record<number, number[]> = {
  1: [4],
  2: [0, 8],
  3: [0, 4, 8],
  4: [0, 2, 6, 8],
  5: [0, 2, 4, 6, 8],
  6: [0, 2, 3, 5, 6, 8],
};

function randomDieFace(): number {
  return Math.floor(Math.random() * 6) + 1;
}

export const GraphicalDice: React.FC<GraphicalDiceProps> = ({
  dice,
  remainingDice,
  diceOwner,
  rollAnimKey,
  isTurnActive,
}) => {
  const [isRolling, setIsRolling] = useState(false);
  const [displayFaces, setDisplayFaces] = useState<number[] | null>(null);

  const isDoubles = dice.length === 2 && dice[0] === dice[1];
  const targetValues =
    dice.length === 0
      ? []
      : isDoubles && isTurnActive
        ? [dice[0], dice[0], dice[0], dice[0]]
        : [...dice];

  useEffect(() => {
    if (rollAnimKey <= 0 || dice.length === 0) {
      setIsRolling(false);
      setDisplayFaces(null);
      return;
    }

    setIsRolling(true);
    const count = isDoubles && isTurnActive ? 4 : dice.length;
    setDisplayFaces(Array.from({ length: count }, randomDieFace));

    const interval = window.setInterval(() => {
      setDisplayFaces(Array.from({ length: count }, randomDieFace));
    }, 65);

    const stopShuffle = window.setTimeout(() => {
      window.clearInterval(interval);
      setDisplayFaces(null);
    }, 360);

    const endAnim = window.setTimeout(() => {
      setIsRolling(false);
    }, 480);

    return () => {
      window.clearInterval(interval);
      window.clearTimeout(stopShuffle);
      window.clearTimeout(endAnim);
    };
  }, [rollAnimKey]); // eslint-disable-line react-hooks/exhaustive-deps

  if (targetValues.length === 0) {
    return null;
  }

  // Mark which dice are still available vs already used
  const unusedPool = [...remainingDice];
  const usedFlags = targetValues.map((val) => {
    if (!isTurnActive) {
      return true;
    }
    const idx = unusedPool.indexOf(val);
    if (idx !== -1) {
      unusedPool.splice(idx, 1);
      return false;
    }
    return true;
  });

  const ownerClass = diceOwner === 'BLACK' ? 'die-black' : 'die-white';

  return (
    <div
      className="board-dice-overlay"
      aria-label={`${diceOwner ?? 'Player'} rolled ${dice.join(' and ')}`}
    >
      {targetValues.map((val, idx) => {
        const shownValue =
          displayFaces && displayFaces[idx] !== undefined ? displayFaces[idx] : val;
        const pips = PIP_LAYOUTS[shownValue] ?? PIP_LAYOUTS[1];
        const isUsed = !isRolling && usedFlags[idx];
        const classes = [
          'graphical-die',
          ownerClass,
          isUsed ? 'die-used' : '',
          isRolling ? 'die-rolling' : '',
        ]
          .filter(Boolean)
          .join(' ');

        return (
          <div
            key={`die-${idx}`}
            className={classes}
            style={isRolling ? { animationDelay: `${idx * 45}ms` } : undefined}
          >
            <div className="pip-grid">
              {Array.from({ length: 9 }, (_, cell) => (
                <span
                  key={cell}
                  className={pips.includes(cell) ? 'pip pip-visible' : 'pip'}
                />
              ))}
            </div>
          </div>
        );
      })}
    </div>
  );
};

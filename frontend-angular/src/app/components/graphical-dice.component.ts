import { Component, Input, OnChanges, OnDestroy, SimpleChanges, signal } from '@angular/core';
import { Player } from '../models/game.models';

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

@Component({
  selector: 'app-graphical-dice',
  standalone: true,
  template: `
    @if (targetValues.length > 0) {
      <div class="board-dice-overlay" [attr.aria-label]="(diceOwner ?? 'Player') + ' rolled ' + dice.join(' and ')">
        @for (val of targetValues; track $index) {
          <div
            class="graphical-die"
            [class.die-black]="diceOwner === 'BLACK'"
            [class.die-white]="diceOwner !== 'BLACK'"
            [class.die-used]="!isRolling() && usedFlags[$index]"
            [class.die-rolling]="isRolling()"
            [style.animationDelay]="isRolling() ? ($index * 45) + 'ms' : null"
          >
            <div class="pip-grid">
              @for (cell of cells; track cell) {
                <span class="pip" [class.pip-visible]="hasPip($index, val, cell)"></span>
              }
            </div>
          </div>
        }
      </div>
    }
  `,
})
export class GraphicalDiceComponent implements OnChanges, OnDestroy {
  @Input() dice: number[] = [];
  @Input() remainingDice: number[] = [];
  @Input() diceOwner: Player | null = null;
  @Input() rollAnimKey = 0;
  @Input() isTurnActive = false;

  readonly cells = [0, 1, 2, 3, 4, 5, 6, 7, 8];
  readonly isRolling = signal(false);
  readonly displayFaces = signal<number[] | null>(null);

  private intervalId?: number;
  private shuffleTimerId?: number;
  private endTimerId?: number;

  get isDoubles(): boolean {
    return this.dice.length === 2 && this.dice[0] === this.dice[1];
  }

  get targetValues(): number[] {
    if (this.dice.length === 0) return [];
    if (this.isDoubles && this.isTurnActive) {
      return [this.dice[0], this.dice[0], this.dice[0], this.dice[0]];
    }
    return [...this.dice];
  }

  get usedFlags(): boolean[] {
    const pool = [...this.remainingDice];
    return this.targetValues.map((val) => {
      if (!this.isTurnActive) return true;
      const idx = pool.indexOf(val);
      if (idx !== -1) {
        pool.splice(idx, 1);
        return false;
      }
      return true;
    });
  }

  hasPip(dieIndex: number, targetVal: number, cell: number): boolean {
    const faces = this.displayFaces();
    const shown = faces && faces[dieIndex] !== undefined ? faces[dieIndex] : targetVal;
    return (PIP_LAYOUTS[shown] ?? PIP_LAYOUTS[1]).includes(cell);
  }

  ngOnChanges(changes: SimpleChanges): void {
    if (changes['rollAnimKey']) {
      this.clearTimers();
      if (this.rollAnimKey <= 0 || this.dice.length === 0) {
        this.isRolling.set(false);
        this.displayFaces.set(null);
        return;
      }
      const count = this.isDoubles && this.isTurnActive ? 4 : this.dice.length;
      this.isRolling.set(true);
      this.displayFaces.set(Array.from({ length: count }, randomDieFace));

      this.intervalId = window.setInterval(() => {
        this.displayFaces.set(Array.from({ length: count }, randomDieFace));
      }, 65);
      this.shuffleTimerId = window.setTimeout(() => {
        if (this.intervalId !== undefined) window.clearInterval(this.intervalId);
        this.displayFaces.set(null);
      }, 360);
      this.endTimerId = window.setTimeout(() => {
        this.isRolling.set(false);
      }, 480);
    }
  }

  ngOnDestroy(): void {
    this.clearTimers();
  }

  private clearTimers(): void {
    if (this.intervalId !== undefined) window.clearInterval(this.intervalId);
    if (this.shuffleTimerId !== undefined) window.clearTimeout(this.shuffleTimerId);
    if (this.endTimerId !== undefined) window.clearTimeout(this.endTimerId);
    this.intervalId = undefined;
    this.shuffleTimerId = undefined;
    this.endTimerId = undefined;
  }
}

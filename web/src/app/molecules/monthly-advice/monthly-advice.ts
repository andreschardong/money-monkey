import { Component, computed, input } from '@angular/core';
import { MatIcon } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { formatPercent } from '../../core/format';
import { MonthPerformance } from '../../core/models';

/**
 * Why the page it sits on should not be taken seriously: a month says next to nothing about a portfolio, and
 * looking often invites trading on noise. The first sentence uses the reader's own finished months.
 */
@Component({
  selector: 'app-monthly-advice',
  imports: [MatIcon, RouterLink],
  template: `
    <mat-icon svgIcon="lightbulb" aria-hidden="true" />
    <div class="body">
      <h2 id="monthly-advice">Judging your investments by the month is not a good idea</h2>
      @if (record(); as text) {
        <p class="record">{{ text }}</p>
      }
      <ul>
        <li><strong>A month is mostly noise.</strong> Prices move on news and mood long before a business changes.</li>
        <li>
          <strong>Looking often feels worse than it is.</strong> The more often you check, the more losses you see, and
          that is what pushes people to sell low and buy back high.
        </li>
        <li>
          <strong>Don’t trade on this page.</strong> A bad month is no reason to sell, and a good one is no reason to
          buy more.
        </li>
      </ul>
      <p>
        Once or twice a year is enough to check your savings, your costs and your mix. The
        <a routerLink="/">overview</a> shows the longer view.
      </p>
      <p class="fine">General guidance, not personal financial advice.</p>
    </div>
  `,
  host: { role: 'note', 'aria-labelledby': 'monthly-advice' },
  styles: `
    :host {
      display: flex;
      gap: 14px;
      padding: 16px 20px;
      border: 1px solid color-mix(in srgb, var(--brass) 45%, transparent);
      border-radius: var(--radius-l);
      background: var(--brass-wash);
      color: var(--ink);
      font-size: 0.875rem;
    }
    mat-icon {
      flex: none;
      color: var(--brass-ink);
    }
    .body {
      display: grid;
      gap: 8px;
      max-width: 72ch;
    }
    h2 {
      font-size: 1.0625rem;
    }
    .record {
      font-size: 0.9375rem;
    }
    ul {
      display: grid;
      gap: 6px;
      margin: 0;
      padding-left: 18px;
    }
    a {
      color: var(--harbour-ink);
    }
    .fine {
      color: var(--ink-2);
      font-size: 0.8125rem;
    }
    @media (max-width: 600px) {
      :host {
        padding: 14px;
      }
      mat-icon {
        display: none;
      }
    }
  `,
})
export class MonthlyAdvice {
  /** Months that are over; the running one would change the count from day to day. */
  readonly finished = input.required<readonly MonthPerformance[]>();
  /** The return over the whole stretch, compounded. */
  readonly total = input<number | null>(null);

  protected readonly record = computed(() => {
    const measured = this.finished().filter((m) => m.gainPercent !== null);
    if (measured.length === 0) {
      return null;
    }
    const down = measured.filter((m) => m.gainPercent! < 0).length;
    const count = `${down} of your ${measured.length} finished ${measured.length === 1 ? 'month' : 'months'} ended down`;
    const total = this.total();
    return down > 0 && total !== null && total > 0
      ? `${count}, yet your investments returned ${formatPercent(total)} over the whole stretch.`
      : `${count}. That says very little about the next one.`;
  });
}

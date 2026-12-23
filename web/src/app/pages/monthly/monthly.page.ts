import { httpResource } from '@angular/common/http';
import { Component, computed, effect, inject, linkedSignal, untracked } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatSlideToggle } from '@angular/material/slide-toggle';
import { RouterLink } from '@angular/router';
import { Auth } from '../../core/auth';
import { FORMAT_PIPES } from '../../core/format';
import { MonthlyPerformance, MonthPerformance } from '../../core/models';
import { DisplayCurrency, MarketStatusStore, RealEstateFilter } from '../../core/stores';
import { Busy } from '../../atoms/busy/busy';
import { Change } from '../../atoms/change/change';
import { SortHeader, TableSort } from '../../atoms/table-sort/table-sort';
import { CurrencySwitch } from '../../molecules/currency-switch/currency-switch';
import { MonthlyAdvice } from '../../molecules/monthly-advice/monthly-advice';
import { Panel } from '../../molecules/panel/panel';
import { StateMessage } from '../../molecules/state-message/state-message';
import { MonthlyChart } from '../../organisms/monthly-chart/monthly-chart';

/** How investments and cash did month by month, under advice not to read much into it. */
@Component({
  selector: 'app-monthly-page',
  imports: [
    RouterLink,
    MatButtonModule,
    MatSlideToggle,
    Busy,
    Change,
    CurrencySwitch,
    MonthlyAdvice,
    MonthlyChart,
    Panel,
    SortHeader,
    StateMessage,
    ...FORMAT_PIPES,
  ],
  templateUrl: './monthly.page.html',
  styleUrl: './monthly.page.scss',
})
export class MonthlyPage {
  protected readonly display = inject(DisplayCurrency);
  protected readonly realEstate = inject(RealEstateFilter);
  protected readonly auth = inject(Auth);
  private readonly marketStatus = inject(MarketStatusStore);

  /** The page is nothing but gains and losses, so it asks for none while they are hidden. */
  private readonly resource = httpResource<MonthlyPerformance>(() =>
    this.auth.showGains()
      ? `/api/overview/monthly?currency=${this.display.value()}${this.realEstate.include() ? '' : '&excludeRealEstate=true'}`
      : undefined,
  );

  private readonly reloadOnNewPrices = effect(() => {
    if (this.marketStatus.pricesVersion() > 0) {
      untracked(() => this.resource.reload());
    }
  });

  /** The last loaded value stays on screen while another currency loads. */
  protected readonly performance = linkedSignal<MonthlyPerformance | undefined, MonthlyPerformance | undefined>({
    source: () => (this.resource.hasValue() ? this.resource.value() : undefined),
    computation: (next, previous) => next ?? previous?.value,
  });

  /** Read by the template only once there is something to show. */
  private readonly months = computed(() => this.performance()!.months);
  /** The months run up to today, so the last one is always still going. */
  protected readonly running = computed(() => this.months().at(-1));
  protected readonly finished = computed(() => this.months().slice(0, -1));

  /** The best and the worst finished month; null until there are two to tell apart. */
  protected readonly extremes = computed(() => {
    const ranked = this.finished()
      .filter((m) => m.gainPercent !== null)
      .sort((a, b) => b.gainPercent! - a.gainPercent!);
    return ranked.length > 1 ? { best: ranked[0], worst: ranked[ranked.length - 1] } : null;
  });

  protected readonly sort = new TableSort({ key: 'month', direction: 'desc' });
  protected readonly rows = computed<MonthPerformance[]>(() =>
    this.sort.apply(this.months(), {
      month: (m) => m.month,
      startValue: (m) => m.startValue,
      netInvested: (m) => m.netInvested,
      income: (m) => m.income,
      endValue: (m) => m.endValue,
      gain: (m) => m.gain,
      gainPercent: (m) => m.gainPercent,
    }),
  );

  protected readonly loading = computed(() => this.resource.isLoading());
  protected readonly failed = computed(() => !!this.resource.error() && !this.performance());

  protected retry(): void {
    this.resource.reload();
  }
}

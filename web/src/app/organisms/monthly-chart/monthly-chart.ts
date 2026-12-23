import { Component, computed, inject, input } from '@angular/core';
import { ChartOptions, EChart, reducedMotion } from '../../atoms/echart/echart';
import { chartTheme } from '../../core/chart-theme';
import { formatDate, formatMoney, formatPercent } from '../../core/format';
import { Currency, MonthPerformance } from '../../core/models';
import { Theme } from '../../core/theme';

/** One bar per month: up from zero for a gain, down for a loss, so the direction never depends on colour alone. */
@Component({
  selector: 'app-monthly-chart',
  imports: [EChart],
  template: `<app-echart
    [options]="options()"
    role="img"
    aria-label="Return per month; the table below has the figures"
  />`,
  styles: `
    :host {
      display: block;
      height: 260px;
    }
    @media (max-width: 640px) {
      :host {
        height: 220px;
      }
    }
  `,
})
export class MonthlyChart {
  /** Oldest first. */
  readonly months = input.required<readonly MonthPerformance[]>();
  readonly currency = input.required<Currency>();

  private readonly theme = inject(Theme);

  protected readonly options = computed<ChartOptions>(() => {
    const t = chartTheme(this.theme.isDark());
    const months = this.months();
    const currency = this.currency();
    const font = getComputedStyle(document.body).fontFamily;

    return {
      animation: !reducedMotion(),
      animationDuration: 400,
      textStyle: { fontFamily: font },
      grid: { left: 4, right: 4, top: 12, bottom: 4, containLabel: true },
      tooltip: {
        trigger: 'axis',
        axisPointer: { type: 'shadow', shadowStyle: { color: t.grid, opacity: 0.5 } },
        backgroundColor: t.tooltipBg,
        borderColor: t.tooltipBorder,
        borderWidth: 1,
        padding: [10, 12],
        extraCssText: 'border-radius: 8px; box-shadow: 0 6px 20px rgb(0 0 0 / 12%);',
        textStyle: { color: t.ink, fontFamily: font, fontSize: 13 },
        formatter: (params: unknown) => {
          const month = months[(params as { dataIndex: number }[])[0].dataIndex];
          return (
            `<div style="color:${t.ink2};font-size:12px">${formatDate(month.month, 'month')}</div>` +
            `<div style="margin-top:4px;font-variant-numeric:tabular-nums">` +
            `<strong>${formatPercent(month.gainPercent)}</strong> ` +
            `<span style="color:${t.ink2}">${formatMoney(month.gain, currency, { signed: true })}</span></div>`
          );
        },
      },
      xAxis: {
        type: 'category',
        data: months.map((m) => formatDate(m.month, 'month')),
        axisLine: { lineStyle: { color: t.axis } },
        axisTick: { show: false },
        // Month names stay at the bottom instead of running through the bars of a losing month.
        axisLabel: { color: t.ink3, hideOverlap: true, onZero: false },
        position: 'bottom',
      },
      yAxis: {
        type: 'value',
        splitNumber: 4,
        axisLabel: {
          color: t.ink3,
          formatter: (value: number) =>
            formatPercent(value, { signed: false, decimals: value !== 0 && Math.abs(value) < 0.02 ? 1 : 0 }),
        },
        splitLine: { lineStyle: { color: t.grid, width: 1, type: 'solid' } },
      },
      series: [
        {
          name: 'Return',
          type: 'bar',
          barMaxWidth: 28,
          barCategoryGap: '25%',
          data: months.map((m) => {
            const loss = m.gainPercent !== null && m.gainPercent < 0;
            return {
              value: m.gainPercent,
              itemStyle: { color: loss ? t.loss : t.gain, borderRadius: loss ? [0, 0, 4, 4] : [4, 4, 0, 0] },
            };
          }),
        },
      ],
    };
  });
}

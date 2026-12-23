import { TestBed } from '@angular/core/testing';
import { drawnChart, fakeEcharts, monthPerformance } from '../../../testing';
import { DARK, LIGHT } from '../../core/chart-theme';
import { Theme } from '../../core/theme';
import { MonthlyChart } from './monthly-chart';

vi.mock('echarts/core', async () => (await import('../../../testing/echarts')).echartsCoreModule());

describe('MonthlyChart', () => {
  beforeEach(() => fakeEcharts.reset());

  function render() {
    const fixture = TestBed.createComponent(MonthlyChart);
    fixture.componentRef.setInput('currency', 'CAD');
    fixture.componentRef.setInput('months', [
      monthPerformance({ month: '2026-08-01', gain: 100, gainPercent: 0.01 }),
      monthPerformance({ month: '2026-09-01', gain: -250, gainPercent: -0.025 }),
      monthPerformance({ month: '2026-10-01', gain: 0, gainPercent: null }),
    ]);
    fixture.detectChanges();
    return fixture;
  }

  const bars = () => drawnChart().series[0].data as { value: number | null; itemStyle: { color: string } }[];

  it('draws a bar per month, gains and losses in their own colours and a gap where nothing was held', () => {
    render();

    expect(drawnChart().series[0].type).toBe('bar');
    expect(bars().map((b) => b.value)).toEqual([0.01, -0.025, null]);
    expect(bars()[0].itemStyle.color).toBe(LIGHT.gain);
    expect(bars()[1].itemStyle.color).toBe(LIGHT.loss);
    expect((drawnChart().xAxis as unknown as { data: string[] }).data).toEqual(['Aug 2026', 'Sep 2026', 'Oct 2026']);
  });

  it('tells the month, the return and the money in the tooltip', () => {
    render();

    const html = drawnChart().tooltip.formatter([{ dataIndex: 1 }]);
    expect(html).toContain('Sep 2026');
    expect(html).toContain('−2.50%');
    expect(html).toContain('−$250.00');
  });

  it('labels the axis in percent, with a decimal only close to zero', () => {
    render();

    const label = drawnChart().yAxis.axisLabel.formatter;
    expect([label(0), label(0.005), label(-0.05), label(0.1)]).toEqual(['0%', '0.5%', '−5%', '10%']);
  });

  it('follows the dark theme', () => {
    TestBed.inject(Theme).preference.set('dark');
    render();

    expect(bars()[0].itemStyle.color).toBe(DARK.gain);
  });
});

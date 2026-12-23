import { TestBed } from '@angular/core/testing';
import { provideAppTesting } from '../../../testing/app-testing';
import { monthPerformance } from '../../../testing/fixtures';
import { MonthPerformance } from '../../core/models';
import { MonthlyAdvice } from './monthly-advice';

describe('MonthlyAdvice', () => {
  async function render(finished: MonthPerformance[], total: number | null = null) {
    TestBed.configureTestingModule({ providers: [provideAppTesting({ routes: [{ path: '**', children: [] }] })] });
    const fixture = TestBed.createComponent(MonthlyAdvice);
    fixture.componentRef.setInput('finished', finished);
    fixture.componentRef.setInput('total', total);
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    return { el, record: () => el.querySelector('.record')?.textContent ?? null };
  }

  const up = monthPerformance({ gainPercent: 0.02 });
  const down = monthPerformance({ gainPercent: -0.03 });

  it('says judging by the month is not a good idea, as a labelled note that points to the overview', async () => {
    const { el, record } = await render([]);

    const heading = el.querySelector('h2')!;
    expect(heading.textContent).toBe('Judging your investments by the month is not a good idea');
    expect(el.getAttribute('role')).toBe('note');
    expect(el.getAttribute('aria-labelledby')).toBe(heading.id);
    expect(el.querySelectorAll('li')).toHaveLength(3);
    expect(el.querySelector('a')?.getAttribute('href')).toBe('/');
    expect(record()).toBeNull();
  });

  it('sets the months that ended down against the return over the whole stretch', async () => {
    const { record } = await render([up, down, up], 0.1234);
    expect(record()).toBe(
      '1 of your 3 finished months ended down, yet your investments returned +12.34% over the whole stretch.',
    );
  });

  it.each([
    ['nothing ended down', [up], 0.02, '0 of your 1 finished month ended down.'],
    ['the whole stretch lost money', [down, up], -0.01, '1 of your 2 finished months ended down.'],
    ['there is no return over the stretch', [down], null, '1 of your 1 finished month ended down.'],
  ])('draws no comfort from the total when %s', async (_case, months, total, start) => {
    const { record } = await render(months, total);
    expect(record()).toBe(`${start} That says very little about the next one.`);
  });

  it('does not count months in which nothing was held', async () => {
    expect((await render([monthPerformance({ gainPercent: null })])).record()).toBeNull();
  });
});

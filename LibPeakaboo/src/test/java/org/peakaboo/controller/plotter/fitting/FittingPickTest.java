package org.peakaboo.controller.plotter.fitting;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.peakaboo.controller.plotter.PlotController;
import org.peakaboo.controller.plotter.SyntheticDataSource;
import org.peakaboo.controller.plotter.view.mode.ChannelViewModeRegistry;
import org.peakaboo.curvefit.curve.fitting.FittingResultView;
import org.peakaboo.curvefit.curve.fitting.fitter.CurveFitterRegistry;
import org.peakaboo.curvefit.curve.fitting.solver.FittingSolverRegistry;
import org.peakaboo.curvefit.peak.fitting.FittingFunctionRegistry;
import org.peakaboo.curvefit.peak.table.Element;
import org.peakaboo.curvefit.peak.table.KrausePeakTable;
import org.peakaboo.curvefit.peak.transition.ITransitionSeries;
import org.peakaboo.curvefit.peak.transition.TransitionShell;
import org.peakaboo.filter.model.FilterRegistry;

public class FittingPickTest {

	private FittingController fitting;
	private int channel;
	private List<ITransitionSeries> overlapping;

	@BeforeClass
	public static void initRegistries() {
		CurveFitterRegistry.init();
		ChannelViewModeRegistry.init();
		FittingFunctionRegistry.init();
		FittingSolverRegistry.init();
		FilterRegistry.init();
	}

	@Before
	public void setUp() {
		PlotController pc = new PlotController(null);
		pc.data().setDataSource(SyntheticDataSource.createWithFeKPeak(5, 2048, 1000f), null, () -> false);
		fitting = pc.fitting();

		KrausePeakTable table = new KrausePeakTable();
		fitting.addTransitionSeries(table.get(Element.Fe, TransitionShell.K));
		fitting.addTransitionSeries(table.get(Element.Mn, TransitionShell.K));

		// Mn Kβ sits on Fe Kα, find a channel where both are intense
		channel = -1;
		for (int i = 0; i < 2048; i++) {
			if (fitting.getIntenseTransitionSeriesAtChannel(i).size() >= 2) {
				channel = i;
				break;
			}
		}
		assertTrue("expected overlapping intense fittings", channel >= 0);

		overlapping = fitting.getIntenseTransitionSeriesAtChannel(channel).stream()
				.sorted(Comparator.comparing(fitting::getFittingResultForTransitionSeries, weakestFirst()))
				.collect(Collectors.toList());
	}

	// The order the plot canvas picks in, smallest fitting first
	private Comparator<FittingResultView> weakestFirst() {
		return Comparator.comparingDouble(fit -> fit.getFit().get(channel));
	}

	@Test
	public void testPicksSmallestContainingFitting() {
		assertEquals(overlapping.get(0), fitting.selectTransitionSeries(channel, fit -> true, weakestFirst(), false));
	}

	@Test
	public void testPointAboveSmallFittingPicksLarger() {
		ITransitionSeries smallest = overlapping.get(0);
		ITransitionSeries picked = fitting.selectTransitionSeries(channel, fit -> !fit.getTransitionSeries().equals(smallest), weakestFirst(), false);
		assertEquals(overlapping.get(1), picked);
	}

	@Test
	public void testPointOutsideAllFallsBackToStrongest() {
		assertEquals(fitting.selectTransitionSeriesAtChannel(channel), fitting.selectTransitionSeries(channel, fit -> false, weakestFirst(), false));
	}

	@Test
	public void testCycleStepsAndWraps() {
		fitting.setHighlightedTransitionSeries(List.of(overlapping.get(0)));
		assertEquals(overlapping.get(1), fitting.selectTransitionSeries(channel, fit -> true, weakestFirst(), true));

		ITransitionSeries last = overlapping.get(overlapping.size() - 1);
		fitting.setHighlightedTransitionSeries(List.of(last));
		assertEquals(overlapping.get(0), fitting.selectTransitionSeries(channel, fit -> true, weakestFirst(), true));
	}

	@Test
	public void testNoCycleIgnoresSelection() {
		fitting.setHighlightedTransitionSeries(List.of(overlapping.get(0)));
		assertEquals(overlapping.get(0), fitting.selectTransitionSeries(channel, fit -> true, weakestFirst(), false));
	}

}

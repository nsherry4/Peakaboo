package org.peakaboo.display.plot;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.logging.Level;

import org.peakaboo.curvefit.curve.fitting.FittingResultSetView;
import org.peakaboo.curvefit.curve.fitting.FittingResultView;
import org.peakaboo.datalabel.DataScope;
import org.peakaboo.datalabel.DataTags;
import org.peakaboo.display.Display;
import org.peakaboo.display.plot.painters.FittingLabel;
import org.peakaboo.display.plot.painters.FittingMarkersPainter;
import org.peakaboo.display.plot.painters.FittingPainter;
import org.peakaboo.display.plot.painters.FittingSumPainter;
import org.peakaboo.filter.model.Filter;
import org.peakaboo.framework.accent.log.OneLog;
import org.peakaboo.framework.accent.numeric.Bounds;
import org.peakaboo.framework.accent.Coord;
import org.peakaboo.framework.cyclops.spectrum.SpectrumCalculations;
import org.peakaboo.framework.cyclops.spectrum.SpectrumView;
import org.peakaboo.framework.cyclops.visualization.Buffer;
import org.peakaboo.framework.cyclops.visualization.ExportableSurface;
import org.peakaboo.framework.cyclops.visualization.ManagedBuffer;
import org.peakaboo.framework.cyclops.visualization.Surface;
import org.peakaboo.framework.cyclops.visualization.Surface.Dash;
import org.peakaboo.framework.cyclops.visualization.drawing.DrawingRequest;
import org.peakaboo.framework.cyclops.visualization.drawing.ViewTransform;
import org.peakaboo.framework.cyclops.visualization.drawing.painters.PainterData;
import org.peakaboo.framework.cyclops.visualization.drawing.painters.axis.AxisPainter;
import org.peakaboo.framework.cyclops.visualization.drawing.painters.axis.LineAxisPainter;
import org.peakaboo.framework.cyclops.visualization.drawing.painters.axis.TitleAxisPainter;
import org.peakaboo.framework.cyclops.visualization.drawing.plot.PlotDrawing;
import org.peakaboo.framework.cyclops.visualization.drawing.plot.painters.PlotPainter;
import org.peakaboo.framework.cyclops.visualization.drawing.plot.painters.SpectrumPainter;
import org.peakaboo.framework.cyclops.visualization.drawing.plot.painters.axis.GridlinePainter;
import org.peakaboo.framework.cyclops.visualization.drawing.plot.painters.axis.GridlinePainter.Config;
import org.peakaboo.framework.cyclops.visualization.drawing.plot.painters.axis.GridlinePainter.Orientation;
import org.peakaboo.framework.cyclops.visualization.drawing.plot.painters.axis.RangeTickFormatter;
import org.peakaboo.framework.cyclops.visualization.drawing.plot.painters.axis.TickFormatter;
import org.peakaboo.framework.cyclops.visualization.drawing.plot.painters.axis.TickMarkAxisPainter;
import org.peakaboo.framework.cyclops.visualization.drawing.plot.painters.plot.DataLabelPainter;
import org.peakaboo.framework.cyclops.visualization.drawing.plot.painters.plot.OriginalDataPainter;
import org.peakaboo.framework.cyclops.visualization.drawing.plot.painters.plot.PlotPalette;
import org.peakaboo.framework.cyclops.visualization.drawing.plot.painters.plot.StackedAreaPainter;
import org.peakaboo.framework.cyclops.visualization.palette.PaletteColour;

public class Plotter {


	
	private int spectrumSize = 2048;
	ManagedBuffer bufferer = new ManagedBuffer(Display.OVERSIZE);
	
	private Coord<Integer> lastSize;
	private PlotDrawing plotDrawing;

	
	public PlotDrawing draw(PlotData data, PlotSettings settings, Surface context, Coord<Integer> size) {
		
		if (settings == null) {
			settings = new PlotSettings();
		}
		

		if (data.spectra.filtered() == null) {
			OneLog.log(Level.WARNING, "Could not draw plot, data (filtered) was null");
			plotDrawing = null;
			return null;
		}
		spectrumSize = data.spectra.filtered().size();

		
		
		//Should be use a buffer, or are we too tight on memory?
		boolean doBuffer = Display.useBuffer(size);

		if (context.getSurfaceDescriptor().isVector()) {
			//We can't do raster-based buffering if the drawing target is vector
			//so just draw directly to the surface
			drawToSurface(data, settings, context, size);
		} else if (context instanceof ExportableSurface) {
			// Never use the screen buffer for exporting. The export size is based
			// on the screen size, so the buffer doesn't invalidate on size. That
			// means it wouldn't redraw and may export a dark mode image (for example).
			drawToSurface(data, settings, context, size);
		} else if (doBuffer) {
			
			Buffer buffer = bufferer.get(size.x, size.y);
			boolean needsRedraw = buffer == null || lastSize == null || !lastSize.equals(size);
			//if there is no cached buffer meeting our size requirements, create it and draw to it
			if (needsRedraw) {
				if (buffer == null) {
					buffer = bufferer.create(context);
				}
				drawToSurface(data, settings, buffer, size);
				lastSize = new Coord<>(size); 
			}
					
			context.rectAt(0, 0, size.x, size.y);
			context.clip();
			context.compose(buffer, 0, 0, 1f);
		} else {
			lastSize = null;
			drawToSurface(data, settings, context, size);
		}
		
		return plotDrawing;

		
	}
	
	
	public PlotDrawing drawToSurface(PlotData data, PlotSettings settings, Surface context, Coord<Integer> size) {
		
		////////////////////////////////////////////////////////////////////
		// Colour Selections
		////////////////////////////////////////////////////////////////////
		PlotMode mode = PlotMode.from(settings);
		PlotChrome chrome = PlotChrome.forMode(mode);
		PlotPalette fittedPalette = PlotPalettes.fitting(mode);
		PlotPalette proposedPalette = PlotPalettes.proposal(mode);
		PlotPalette selectedPalette = PlotPalettes.selection(mode);
		

		
				
		////////////////////////////////////////////////////////////////////
		// Common Values Setup
		////////////////////////////////////////////////////////////////////
		//The max signal intensity is different than the plot's maximum displayable value, since it leaves a bit of padding room at the top
		float plotMaxSignal = getMaxIntensity(data);
		float plotMaxValue = PlotDrawing.getDataScale(plotMaxSignal, settings.logTransform, true);
		
		TickFormatter tickRight = new RangeTickFormatter(0.0f, plotMaxValue)
				.withLog(settings.logTransform)
				.withRotate(true)
				.withPad(true);
		TickFormatter tickBottom = new RangeTickFormatter(data.calibration.getMinEnergy(), data.calibration.getMaxEnergy()).withRotate(false);
		TickFormatter tickTop = null;
		TickFormatter tickLeft = new RangeTickFormatter(0.0f, plotMaxValue)
				.withLog(settings.logTransform)
				.withRotate(true)
				.withPad(true);
		
		
		
		////////////////////////////////////////////////////////////////////
		// Plot Painters
		////////////////////////////////////////////////////////////////////
		List<PlotPainter> plotPainters = new ArrayList<>();
		
		//draw grid lines. We do this right up front so they're behind everything else
		plotPainters.add(new GridlinePainter(new Config(Orientation.HORIZONTAL, tickLeft, chrome.gridHMajor(), chrome.gridHMinor(), null)));
		plotPainters.add(new GridlinePainter(new Config(Orientation.VERTICAL, tickBottom, chrome.gridVMajor(), chrome.gridVMajor(), new Dash(new float[] {3}, 0))));
		
		

		// draw the filtered data
		plotPainters.add(getPlotPainter(data, chrome));

		
		// draw the original data
		if (data.spectra.raw() != null && settings.backgroundShowOriginal) {
			SpectrumView originalData = data.spectra.raw();
			plotPainters.add(new OriginalDataPainter(originalData, chrome.originalDataColour()));
		}
		
			
		
		//Filter previews
		for (Filter f : data.filters) {
			if (!f.isPreviewOnly() || !f.isEnabled()) { continue; }
			plotPainters.add(createFilterPreviewPainter(data, f, chrome));
		}
		
		
		////////////////////////////////////////////
		// Curve Fitting Plot Painters
		////////////////////////////////////////////
		
		//Labels describing fits
		List<FittingLabel> fitLabels = createFittingLabels(data, settings.showElementFitIntensities, selectedPalette, fittedPalette, proposedPalette);
		
		
		//Draw fits
		plotPainters.addAll(getFittingPainters(data, settings, fittedPalette, selectedPalette));

		//Draw proposed fits
		plotPainters.addAll(getProposedFittingPainters(data, settings, proposedPalette));
		
		//Element transition marker lines
		if (data.selectionResults != null && settings.showElementFitMarkers) {
			plotPainters.add(new FittingMarkersPainter(data.selectionResults.getParameters(), fitLabels));
		}
		
		//Fitting Labels/Titles
		if (data.selectionResults != null) {
			plotPainters.add(new DataLabelPainter(fitLabels));
		}

		
		
		////////////////////////////////////////////////////////////////////
		// Axis Painters
		////////////////////////////////////////////////////////////////////

		PaletteColour cForeground = chrome.axisForeground();
		
		List<AxisPainter> axisPainters = new ArrayList<>();
		
		//Disclaimer line showing any DataLabels describing how the data was processed
		String disclaimer = DataTags.summary(data.dataTags, DataScope.PLOT).orElse(null);
		boolean hasTitle = settings.title != null;
		if (disclaimer != null && !hasTitle) {
			// Show the disclaimer below the x-axis label when there is no title visible
			axisPainters.add(new TitleAxisPainter(TitleAxisPainter.SCALE_TEXT, cForeground, null, null, null, disclaimer));
		}
		
		// Axis Titles and Lines
		axisPainters.add(new TitleAxisPainter(TitleAxisPainter.SCALE_TITLE, cForeground,  "Relative Intensity", null, settings.title, "Energy (keV)"));
		if (disclaimer != null && hasTitle) {
			// Show the disclaimer below the title when there is a title visible
			axisPainters.add(new TitleAxisPainter(TitleAxisPainter.SCALE_TEXT, cForeground, null, null, disclaimer, null));
		}
		axisPainters.add(new TickMarkAxisPainter(cForeground, tickRight, tickBottom, tickTop, tickLeft));
		axisPainters.add(new LineAxisPainter(cForeground, true, true, false, true));

		
		
		////////////////////////////////////////////////////////////////////
		// Draw
		////////////////////////////////////////////////////////////////////
		
		//Create the DrawingRequest object
		DrawingRequest dr = createDrawingRequest(data, size, settings, context);
		
		clearSurface(context, chrome, size);
		plotDrawing = new PlotDrawing(context, dr, plotPainters, axisPainters);
		plotDrawing.draw();
				
		return plotDrawing;
		
	}
	
	
	private Collection<? extends PlotPainter> getFittingPainters(
			PlotData data, 
			PlotSettings settings,
			PlotPalette fittedPalette, 
			PlotPalette selectedPalette) {

		List<PlotPainter> plotPainters = new ArrayList<>();
		
		if (data.selectionResults != null) {
			
			if (settings.showIndividualFittings) {
				//draw the selected & highlighted results here, since we always draw the highlight
				//on top of the black curve to be consistent
				plotPainters.add(new FittingPainter(data.selectionResults, fittedPalette));
				plotPainters.add(new FittingSumPainter(data.selectionResults.getTotalFit(), fittedPalette, false));
			} else {			
				plotPainters.add(new FittingSumPainter(data.selectionResults.getTotalFit(), fittedPalette, true));
			}
			
			//highlighted fittings
			FittingResultSetView highlightedResults = data.selectionResults.subsetIntersect(data.highlightedTransitionSeries);
			if (!highlightedResults.isEmpty()) {
				plotPainters.add(new FittingPainter(highlightedResults, selectedPalette));
			}
		}
		
		return plotPainters;
		
	}

	private List<PlotPainter> getProposedFittingPainters(
			PlotData data, 
			PlotSettings settings,
			PlotPalette proposedPalette) {

		List<PlotPainter> plotPainters = new ArrayList<>();
		if (!data.proposedTransitionSeries.isEmpty()) {
			if (settings.showIndividualFittings) {
				plotPainters.add(new FittingPainter(data.proposedResults, proposedPalette));
			} else {
				plotPainters.add(new FittingSumPainter(data.proposedResults.getTotalFit(), proposedPalette, true));
			}

			plotPainters.add(
				new FittingSumPainter(SpectrumCalculations.addLists(
						data.proposedResults.getTotalFit(),
						data.selectionResults.getTotalFit()), proposedPalette, false)
			);
		}
		
		return plotPainters;
		
	}

	private List<FittingLabel> createFittingLabels(
			PlotData data, 
			boolean showElementFitIntensities,
			PlotPalette selectedPalette, 
			PlotPalette fittedPalette,
			PlotPalette proposedPalette) {
		
		List<FittingLabel> fitLabels = new ArrayList<>();
		if (data.selectionResults != null) {
			for (FittingResultView fit : data.selectionResults.getFits()) {
				if (data.highlightedTransitionSeries.contains(fit.getTransitionSeries())) {
					fitLabels.add(new FittingLabel(fit, selectedPalette, data.calibration, data.annotations.get(fit.getTransitionSeries()), showElementFitIntensities));		
				} else {
					fitLabels.add(new FittingLabel(fit, fittedPalette, data.calibration, data.annotations.get(fit.getTransitionSeries()), showElementFitIntensities));
				}
				
			}
		}
		if (data.proposedResults != null) {
			for (FittingResultView fit : data.proposedResults.getFits()) {
				fitLabels.add(new FittingLabel(fit, proposedPalette, data.calibration, data.annotations.get(fit.getTransitionSeries()), showElementFitIntensities));
			}
		}
		return fitLabels;
	}

	private PlotPainter createFilterPreviewPainter(PlotData data, Filter f, PlotChrome chrome) {
		return new SpectrumPainter(data.spectra.deltas().get(f)) {

			@Override
			public void drawElement(PainterData p)
			{
				traceData(p);
				p.context.setSource(chrome.filterPreviewFill());
				p.context.fillPreserve();
				p.context.setSource(chrome.filterPreviewStroke());
				p.context.stroke();

			}
		};
	}

	private DrawingRequest createDrawingRequest(
			PlotData data, 
			Coord<Integer> size, 
			PlotSettings settings,
			Surface context) {
		DrawingRequest dr = new DrawingRequest();
		dr.imageWidth = (float) size.x;
		dr.imageHeight = (float) size.y;
		dr.viewTransform = settings.logTransform ? ViewTransform.LOG : ViewTransform.LINEAR;
		dr.unitSize = (data.calibration.getMaxEnergy() - data.calibration.getMinEnergy()) / (float)data.calibration.getDataWidth();
		dr.drawToVectorSurface = context.isVectorSurface();
		dr.dataWidth = data.calibration.getDataWidth();
		dr.maxYIntensity = getMaxIntensity(data);
		return dr;
	}

	private float getMaxIntensity(PlotData data) {
		//if the filtered data somehow becomes taller than the maximum value from the raw data, we don't want to clip it.
		//but if the fitlered data gets weaker, we still want to scale it to the original data, so that its shrinking is obvious
		float maxIntensity = Math.max(data.dataset.getAnalysis().maximumIntensity(), data.spectra.filtered().max());
		
		//when not using the consistent scale, scale each spectra against itself
		if (!data.consistentScale) {
			maxIntensity = data.spectra.filtered().max();
		}
		
		return maxIntensity;
	}

	private void clearSurface(Surface context, PlotChrome chrome, Coord<Integer> size) {
		context.rectAt(0, 0, (float)size.x, (float)size.y);
		context.setSource(chrome.background());
		context.fill();
	}

	public PaletteColour getPlotBackground(PlotSettings settings) {
		return PlotChrome.forMode(PlotMode.from(settings)).background();
	}

	protected SpectrumPainter getPlotPainter(PlotData data, PlotChrome chrome) {
		return new StackedAreaPainter(data.spectra.filtered(), chrome.dataFill(), chrome.dataStroke());
	}

	public PlotDrawing getPlot() {
		return plotDrawing;
	}
	

	public int getChannel(int x) {
		if (plotDrawing == null) return -1;

		Coord<Bounds<Float>> axesSize;
		int channel;

		axesSize = plotDrawing.getPlotOffsetFromBottomLeft();

		float plotWidth = axesSize.x.end - axesSize.x.start;
		x -= axesSize.x.start;

		if (x < 0) return -1;

		channel = (int) ((x / plotWidth) * spectrumSize);
		return channel;

	}

	/**
	 * Returns the y coordinate at which the given value would be drawn, or NaN if
	 * nothing has been drawn yet. This mirrors the value transform in {@link PlotPainter}.
	 */
	public float getY(float value) {
		if (plotDrawing == null) return Float.NaN;

		DrawingRequest dr = plotDrawing.getDR();
		Bounds<Float> axesY = plotDrawing.getPlotOffsetFromBottomLeft().y;
		float plotHeight = axesY.end - axesY.start + 1;

		if (dr.viewTransform == ViewTransform.LOG) value = (float)Math.log1p(value);
		float fraction = value / PlotDrawing.getDataScale(dr);
		return axesY.start + plotHeight - fraction * plotHeight;
	}
	
	
	public void invalidate() {
		lastSize = null;
		plotDrawing = null;
	}
	
}

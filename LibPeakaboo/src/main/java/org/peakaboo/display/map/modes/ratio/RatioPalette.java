package org.peakaboo.display.map.modes.ratio;

import org.peakaboo.framework.cyclops.visualization.palette.ColourStopPalette;
import org.peakaboo.framework.cyclops.visualization.palette.Gradient;

public class RatioPalette extends ColourStopPalette {

	public RatioPalette(int steps, Gradient gradient) {
		super(steps, gradient, true);
	}

}

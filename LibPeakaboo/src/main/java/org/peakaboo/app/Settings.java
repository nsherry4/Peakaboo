package org.peakaboo.app;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.logging.Level;

import org.peakaboo.curvefit.curve.fitting.fitter.CurveFitter;
import org.peakaboo.curvefit.curve.fitting.fitter.CurveFitterRegistry;
import org.peakaboo.curvefit.curve.fitting.solver.FittingSolver;
import org.peakaboo.curvefit.curve.fitting.solver.FittingSolverRegistry;
import org.peakaboo.curvefit.peak.detector.DetectorMaterialType;
import org.peakaboo.curvefit.peak.fitting.FittingFunction;
import org.peakaboo.curvefit.peak.fitting.FittingFunctionRegistry;
import org.peakaboo.framework.accent.Platform;
import org.peakaboo.framework.accent.log.OneLog;
import org.peakaboo.framework.bolt.plugin.core.BoltPlugin;
import org.peakaboo.framework.bolt.plugin.core.PluginCollection;
import org.peakaboo.framework.bolt.plugin.core.PluginDescriptor;
import org.peakaboo.framework.bolt.plugin.core.PluginPreset;
import org.peakaboo.framework.cyclops.visualization.palette.Gradient;
import org.peakaboo.framework.cyclops.visualization.palette.Gradients;
import org.peakaboo.framework.druthers.settings.DummySettingsStore;
import org.peakaboo.framework.druthers.settings.SettingsStore;
import org.peakaboo.framework.druthers.settings.YamlSettingsStore;

public class Settings {

	protected static SettingsStore provider = new DummySettingsStore();
	
	public static void inject(SettingsStore provider) {
		Settings.provider = provider;
	}
	
	public static void load(File directory) throws IOException {
		  provider = new YamlSettingsStore(directory);
	}
	
	public static void load(SettingsStore impl) {
		  provider = impl;
	}
	
	public static SettingsStore provider() {
		if (provider == null || provider instanceof DummySettingsStore) {
			throw new RuntimeException("Settings provider has not been initialized");
		}
		return provider;
	}
	
	
	// App settings included here directly (instead of through some Controller)
	// generally require an application restart, as there is no event system to
	// notify the app of changes
	private static final String DISK_BACKED = "org.peakaboo.app.diskbacked";
	public static boolean isDiskstore() {
		return provider.getBoolean(DISK_BACKED, true);
	}
	public static void setDiskstore(boolean diskBacked) {
		provider.setBoolean(DISK_BACKED, diskBacked);
	}
	
	
	private static final String VERBOSE_LOGGING = "org.peakaboo.app.verbose-logging";
	public static boolean isVerboseLogging() {
		return provider.getBoolean(VERBOSE_LOGGING, false);
	}
	public static void setVerboseLogging(boolean verbose) {
		provider.setBoolean(VERBOSE_LOGGING, verbose);
		OneLog.setVerbose(verbose);
	}
	
	
	
	private static final String THREAD_COUNT = "org.peakaboo.app.threadcount";
	public static int getThreadCount() {
		return provider.getInt(THREAD_COUNT, Platform.cores());
	}
	public static void setThreadCount(int threadcount) {
		provider.setInt(THREAD_COUNT, threadcount);
	}
	

	private static final String HEAP_SIZE_MB = "org.peakaboo.app.heapsize-megabytes";
	public static int getHeapSizeMegabytes() {
		return provider.getInt(HEAP_SIZE_MB, Math.min(Math.max(128, (int)(Platform.maxHeap() * 0.75f)), 2048)  );
	}
	public static void setHeapSizeMegabytes(int size) {
		if (size < 128) { size = 128; }
		if (size > Platform.maxHeap()) { size = (int) Platform.maxHeap(); }
		provider.setInt(HEAP_SIZE_MB, size);
		writeHeapConfig();
	}
	
	
	private static final String HEAP_SIZE_PERCENT = "org.peakaboo.app.heapsize-percent";
	public static int getHeapSizePercent() {
		return provider.getInt(HEAP_SIZE_PERCENT, 75);
	}
	public static void setHeapSizePercent(int size) {
		if (size > 95) { size = 95; }
		if (size < 2) { size = 2; }
		provider.setInt(HEAP_SIZE_PERCENT, size);
		writeHeapConfig();
	}
	
	
	private static final String HEAP_SIZE_IS_PERCENT = "org.peakaboo.app.heapsize-is-percent";
	public static boolean isHeapSizePercent() {
		return provider.getBoolean(HEAP_SIZE_IS_PERCENT, true);
	}
	public static void setHeapSizeIsPercent(boolean isPercent) {
		provider.setBoolean(HEAP_SIZE_IS_PERCENT, isPercent);
		writeHeapConfig();
	}

	
	private static void writeHeapConfig() {
		int size;
		String jvmOption;

		if (isHeapSizePercent()) {
			size = getHeapSizePercent();
			if (size < 2 || size > 95) {
				throw new IllegalArgumentException("Invalid heap size");
			}
			jvmOption = "java-options=-XX:MaxRAMPercentage=" + size;
		} else {
			size = getHeapSizeMegabytes();
			if (size < 128 || size > Platform.maxHeap()) {
				throw new IllegalArgumentException("Invalid heap size");
			}
			jvmOption = "java-options=-Xmx" + size + "m";
		}

		//Load the system-wide cfg file for the jpackage launcher
		try {
			File sourceCFG = Platform.systemCFGFile();
			String cfgContents = Files.readString(sourceCFG.toPath());
			//replace the default memory option with the new one
			cfgContents = cfgContents.replace("java-options=-XX:MaxRAMPercentage=75", jvmOption);
			File userCFG = Platform.userCFGFile();
			// Nothing else creates this directory since the launcher only checks and reads
			File userCFGDir = userCFG.getParentFile();
			if (userCFGDir != null && !userCFGDir.exists()) {
				// Needs to be created
				boolean success = userCFGDir.mkdirs();
				if (!success) {
					throw new IOException("Cannot create directory " + userCFGDir.getPath());
				}
			}
			Files.writeString(userCFG.toPath(), cfgContents);
		} catch (IOException | RuntimeException e) {
			OneLog.log(Level.WARNING, "Cannot write to per-user cfg file", e);
		}

	}

	private static final String MAP_PALETTE = "org.peakaboo.app.map-palette";
	public static void setDefaultMapPalette(Gradient g) {
		provider.set(MAP_PALETTE, g.getName());
	}

	public static Gradient getDefaultMapPalette() {
		String name = provider.get(MAP_PALETTE, Gradients.DEFAULT.getName());
		return Gradients.forName(name).orElse(Gradients.DEFAULT);
	}


	// Toggle exported images using light backgrounds even in dark mode
	private static final String LIGHT_EXPORTS = "org.peakaboo.app.light-exports";
	public static boolean isLightExports() {
		return provider.getBoolean(LIGHT_EXPORTS, true);
	}
	public static void setLightExports(boolean light) {
		provider.setBoolean(LIGHT_EXPORTS, light);
	}


	// User defaults for per-session fitting settings like curve fitter and solver.
	private static final String DEFAULT_CURVE_FITTER = "org.peakaboo.app.session-default.curve-fitter";
	public static CurveFitter getDefaultCurveFitter() {
		return defaultInstance(DEFAULT_CURVE_FITTER, CurveFitterRegistry.system());
	}
	public static void setDefaultCurveFitter(CurveFitter fitter) {
		provider.set(DEFAULT_CURVE_FITTER, fitter.pluginUUID());
	}

	private static final String DEFAULT_FITTING_SOLVER = "org.peakaboo.app.session-default.fitting-solver";
	public static FittingSolver getDefaultFittingSolver() {
		return defaultInstance(DEFAULT_FITTING_SOLVER, FittingSolverRegistry.system());
	}
	public static void setDefaultFittingSolver(FittingSolver solver) {
		provider.set(DEFAULT_FITTING_SOLVER, solver.pluginUUID());
	}

	private static final String DEFAULT_FITTING_FUNCTION = "org.peakaboo.app.session-default.fitting-function";
	public static PluginDescriptor<FittingFunction> getDefaultFittingFunction() {
		return defaultPlugin(DEFAULT_FITTING_FUNCTION, FittingFunctionRegistry.system());
	}
	public static void setDefaultFittingFunction(PluginDescriptor<FittingFunction> function) {
		provider.set(DEFAULT_FITTING_FUNCTION, function.getUUID());
	}

	private static final String DEFAULT_DETECTOR_MATERIAL = "org.peakaboo.app.session-default.detector-material";
	public static DetectorMaterialType getDefaultDetectorMaterial() {
		try {
			return DetectorMaterialType.valueOf(provider.get(DEFAULT_DETECTOR_MATERIAL, ""));
		} catch (IllegalArgumentException e) {
			return DetectorMaterialType.getDefault();
		}
	}
	public static void setDefaultDetectorMaterial(DetectorMaterialType material) {
		provider.set(DEFAULT_DETECTOR_MATERIAL, material.name());
	}

	private static final String DEFAULT_ESCAPE_PEAKS = "org.peakaboo.app.session-default.escape-peaks";
	public static boolean getDefaultEscapePeaks() {
		return provider.getBoolean(DEFAULT_ESCAPE_PEAKS, true);
	}
	public static void setDefaultEscapePeaks(boolean show) {
		provider.setBoolean(DEFAULT_ESCAPE_PEAKS, show);
	}

	/**
	 * Returns the plugin stored under the given key, or the registry's preset if
	 * none is stored or the stored one is no longer available
	 */
	private static <P extends BoltPlugin, R extends PluginCollection<P> & PluginPreset<P>> PluginDescriptor<P> defaultPlugin(String key, R registry) {
		String uuid = provider.get(key, null);
		if (uuid == null) { return registry.getPreset(); }
		return registry.getByUUID(uuid).orElseGet(registry::getPreset);
	}

	/**
	 * Returns an instance of the plugin stored under the given key, falling back to
	 * the preset if it isn't available or can't be created
	 */
	private static <P extends BoltPlugin, R extends PluginCollection<P> & PluginPreset<P>> P defaultInstance(String key, R registry) {
		return defaultPlugin(key, registry).create().orElseGet(registry::getPresetInstance);
	}

}

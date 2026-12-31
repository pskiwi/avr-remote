/*
 * Copyright the original author or authors.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package de.pskiwi.avrremote.models;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import android.content.Context;
import de.pskiwi.avrremote.AVRSettings;
import de.pskiwi.avrremote.R;
import de.pskiwi.avrremote.core.ConnectionConfiguration;
import de.pskiwi.avrremote.core.IParameterConverter;
import de.pskiwi.avrremote.core.OptionType;
import de.pskiwi.avrremote.core.RenameService;
import de.pskiwi.avrremote.core.Selection;
import de.pskiwi.avrremote.core.Zone;
import de.pskiwi.avrremote.core.ZoneState.OptionGroup;
import de.pskiwi.avrremote.core.display.DisplayManager.DisplayType;
import de.pskiwi.avrremote.http.AVRXMLInfo;
import de.pskiwi.avrremote.http.DeviceDescription;
import de.pskiwi.avrremote.log.Logger;

public final class ModelConfigurator {

	/** "AVR-3310-G (experimental)" -> "AVR-3310" */
	private static final Pattern GENERATED_VARIANT = Pattern
			.compile("(.+)-G\\s*(\\(.*\\))?\\s*");

	public ModelConfigurator(Context ctx, RenameService renameService) {
		this.ctx = ctx;
		this.renameService = renameService;
		currentReceiver = AVRSettings.getAVRIndex(ctx);
		update();
	}

	/**
	 * Nur für Tests: ohne Context, das Modell kommt von außen über
	 * {@link #setModel(IAVRModel)}.
	 */
	ModelConfigurator(IAVRModel model) {
		this.ctx = null;
		this.renameService = null;
		this.model = model;
	}

	/** Nur für Tests, im Betrieb setzt {@link #update()} das Modell. */
	void setModel(IAVRModel model) {
		this.model = model;
	}

	public void update() {
		updateArea();
		alignStoredModelNames();
		model = createModel(AVRSettings.getAVRModel(ctx, currentReceiver));
		Logger.info("model is " + model.getClass().getName() + " area is "
				+ area);

		updateZoneState();

	}

	private void updateArea() {
		area = ModelArea.resolve(AVRSettings.getAVRModelArea(ctx),
				AVRSettings.getReportedArea(ctx, currentReceiver));
		Logger.info("Area set to " + area);
	}

	/**
	 * Gespeichert ist der ganze Listeneintrag, bis 1.8.0 bei vielen Modellen
	 * samt "(experimental)". Ohne den Zusatz in der heutigen Liste findet
	 * {@link #createModel(String)} die Klasse zwar weiter, aber die
	 * Einstellungen markieren keinen Eintrag mehr und das Receiver-Menü zeigt
	 * den alten Text. Deshalb wird der gespeicherte Wert bei jedem Laden auf
	 * die heutige Schreibweise der Liste gebracht - für alle Receiver, weil
	 * das Menü alle zeigt.
	 */
	private void alignStoredModelNames() {
		final String[] names = ctx.getResources().getStringArray(
				R.array.modelNames);
		for (int i = 0; i < AVRSettings.MAX_RECEIVERS; i++) {
			final String stored = AVRSettings.getAVRModel(ctx, i);
			final String current = currentListName(stored, names);
			if (!current.equals(stored)) {
				Logger.info("model name [" + stored + "] -> [" + current + "]");
				AVRSettings.setAVRModel(ctx, current, i);
			}
		}
	}

	/**
	 * Die heutige Schreibweise von {@code stored} in {@code names}, verglichen
	 * wie beim Modellvorschlag: ohne Bindestriche, Leerzeichen, Groß/Klein und
	 * Zusatz in Klammern. Ohne Treffer bleibt der Wert, wie er ist. Eindeutig
	 * ist das nur, solange keine zwei Listeneinträge gleich normalisieren -
	 * das prüft {@code ModelSuggestionTest.everyListEntryIsUniqueAndFindsItself}.
	 *
	 * In 1.8.0 standen die generierten Modelle als "AVR-3310-G (experimental)"
	 * neben den handgeschriebenen. Seitdem gibt es nur noch das generierte,
	 * ohne "-G": ein gespeicherter Name mit "-G" wechselt auf den ohne. Ohne
	 * diesen Schritt landete er still bei {@link AVRGeneric}.
	 */
	static String currentListName(String stored, String[] names) {
		final String match = ModelSuggestion.match(stored, names);
		if (match != null) {
			return match;
		}
		final Matcher variant = GENERATED_VARIANT.matcher(stored);
		if (variant.matches()) {
			final String successor = ModelSuggestion.match(variant.group(1),
					names);
			if (successor != null) {
				return successor;
			}
		}
		return stored;
	}

	/**
	 * Löst den Namen aus den Einstellungen per Reflection in die Modellklasse
	 * auf: "AVR-3310" -> {@link AVR3310}, "ASD-51 (experimental)" ->
	 * {@link ASD51}. Schlägt das fehl, gibt es nur einen Log-Eintrag und
	 * {@link AVRGeneric}, der Anwender merkt davon nichts. Deshalb prüft
	 * {@code ModelConfiguratorTest} alle Einträge aus
	 * {@code @array/modelNames}.
	 */
	static IAVRModel createModel(String modelName) {
		// "AVR-3310" -> "AVR3310"
		final String am = modelName.replace("-", "").trim();
		final String avrModel;
		// "(experimental)" weg
		int p = am.indexOf("(");
		if (p != -1) {
			avrModel = am.substring(0, p).trim();
		} else {
			avrModel = am;
		}
		if (avrModel.length() == 0) {
			return new AVRGeneric();
		}
		try {
			return (IAVRModel) Class
					.forName("de.pskiwi.avrremote.models." + avrModel)
					.getDeclaredConstructor().newInstance();
		} catch (Exception x) {
			Logger.error("create " + avrModel + " failed", x);
			return new AVRGeneric();
		}
	}

	private void updateZoneState() {
		Logger.info("update zone state ...");
		if (xmlState != null && xmlState.isDefined()
				&& AVRSettings.isUseReceiverSettings(ctx)) {
			Logger.info("update zone state from XML");
			Logger.info("inputs:" + xmlState.getInputSelection());

			inputSelection.update(xmlState.getInputSelection(model
					.getInputSelection(area)));
			Logger.info("input selection : " + inputSelection);
			int zone = 0;
			for (String s : xmlState.getZoneRenames()) {
				if (zone < model.getZoneCount()) {
					if (s.trim().length() > 0) {
						renameService.setZoneName(Zone.fromNumber(zone), s);
					}
				}
				zone++;
			}
			for (Zone z : Zone.values()) {
				final List<String> quickNames = xmlState.getQuickNames(z);
				if (!quickNames.isEmpty()) {
					renameService.setQuickName(z, quickNames);
				}
			}
			renameService.save();
		} else {
			Logger.info("update zone state from model");
			inputSelection.update(model.getInputSelection(area));
		}

		surroundSelection.update(model.getSurroundSelection(area));
		videoSelection.update(model.getVideoSelection(area));
	}

	public IAVRModel getModel() {
		return model;
	}

	/** Whether the receiver has already told the names of its inputs. */
	public boolean hasXMLInfo() {
		return xmlState != null && xmlState.isDefined();
	}

	public ModelArea getArea() {
		return area;
	}

	/** Die Region, die ohne Auswahl von Hand gälte. */
	public ModelArea getAutomaticArea() {
		return ModelArea.resolve("",
				AVRSettings.getReportedArea(ctx, currentReceiver));
	}

	public ConnectionConfiguration getConnectionConfig() {
		return new ConnectionConfiguration(AVRSettings.getAVRIP(ctx,
				currentReceiver));
	}

	public int getZoneCount() {
		int max = model.getZoneCount();
		String avrZoneCount = AVRSettings.getAVRZoneCount(ctx).toUpperCase()
				.trim();
		if (avrZoneCount.length() == 0 || avrZoneCount.equals("DEFAULT")) {
			return max;
		}
		int c = Integer.parseInt(avrZoneCount);
		if (c <= max) {
			return c;
		}
		return max;
	}

	/**
	 * @param receiverNr der Receiver, von dem {@code state} stammt, und
	 * @param ip seine Adresse, wie sie in den Einstellungen steht. Beides vor
	 *            dem Abruf gelesen: währenddessen kann der Anwender umschalten,
	 *            und die Region des einen gehört nicht zum anderen.
	 */
	public void setXMLInfol(AVRXMLInfo state, int receiverNr, String ip) {
		Logger.info("got XML State");
		this.xmlState = state;
		xmlProblem = null;
		final String salesArea = state.getSalesArea();
		final ModelArea reported = ModelArea.fromSalesArea(salesArea);
		Logger.info("SalesArea [" + salesArea + "] -> " + reported);
		if (reported != null) {
			AVRSettings.setReportedArea(ctx, reported, receiverNr, ip);
			updateArea();
		}
		updateZoneState();
	}

	public String getXMLInfo() {
		final String problem = xmlProblem;
		if (xmlState == null) {
			return "(No XML-Info: " + problem + ")";
		}
		return xmlState.getInfo()
				+ (problem == null ? "" : "\n(last attempt: " + problem + ")");
	}

	/** Warum die letzte Abfrage der Weboberfläche nichts ergab. */
	public void setXMLProblem(String reason) {
		xmlProblem = reason;
	}

	/** Warum es keine UPnP-Beschreibung gibt. */
	public void setDeviceProblem(String reason) {
		deviceProblem = reason;
	}

	public String getDeviceProblem() {
		return deviceProblem;
	}

	// geschrieben auf dem Hintergrund-Thread aus StatusAreaManager
	private volatile String xmlProblem = NOT_QUERIED;
	private volatile String deviceProblem = NOT_QUERIED;
	private static final String NOT_QUERIED = "not queried yet";

	/**
	 * Uebernommen wird nur, was da ist: ein Fehlversuch - Receiver im Standby,
	 * kein UPnP auf 8080 - darf nicht loeschen, was ein geglueckter Abruf
	 * ergeben hat, sonst stuende im Bericht wieder "not available" fuer ein
	 * Geraet, das laengst identifiziert war.
	 *
	 * Damit die Angabe deshalb nicht irgendwann das falsche Geraet beschreibt,
	 * haengt die Adresse mit dran, aus der sie stammt. Das deckt beide
	 * Wechsel ab: den auf einen anderen Receiver und die geaenderte IP
	 * desselben.
	 */
	public void setDeviceDescription(DeviceDescription description, String ip) {
		if (description != null) {
			knownDevice = new KnownDevice(description, ip);
		}
	}

	/**
	 * Was der Receiver per UPnP ueber sich sagt, oder null. Steht im
	 * Feedback-Bericht und wird dort nur gelesen - der Abruf laeuft im
	 * Hintergrund (StatusAreaManager), damit kein Netzzugriff am
	 * Berichtspfad haengt.
	 */
	public DeviceDescription getDeviceDescription() {
		final KnownDevice known = knownDevice;
		if (known == null
				|| !known.ip.equals(getConnectionConfig().getIP())) {
			return null;
		}
		return known.description;
	}

	/**
	 * Beschreibung und Adresse als Paar, damit nie die eine ohne die andere
	 * wechselt: geschrieben wird auf dem Hintergrund-Thread aus
	 * StatusAreaManager, gelesen auf dem des Feedback-Berichts.
	 */
	private static final class KnownDevice {

		KnownDevice(DeviceDescription description, String ip) {
			this.description = description;
			this.ip = ip;
		}

		private final DeviceDescription description;
		private final String ip;
	}

	public Selection getInputSelection() {
		return inputSelection;
	}

	public Selection getSurroundSelection() {
		return surroundSelection;
	}

	public Selection getVideoSelection() {
		return videoSelection;
	}

	public boolean isInput(String s) {
		for (String i : inputSelection.getValues()) {
			if (i.equals(s)) {
				return true;
			}
		}
		for (String i : AVRGeneric.DEFAULT_INPUTS) {
			if (i.equals(s)) {
				return true;
			}
		}

		return false;
	}

	public void selectReceiver(int i) {
		currentReceiver = i;
		AVRSettings.setAVRIndex(ctx, currentReceiver);
	}

	public int getCurrentReceiver() {
		return currentReceiver;
	}

	public int getIPodDisplayRows() {
		return model.getIPodDisplayRows();
	}

	private boolean isIpodInput(String input) {
		if (input.contains("IPOD") || "IPD".equals(input)) {
			return true;
		}
		final String iPodInput = AVRSettings.getIPodInput(ctx);
		if (iPodInput.length() > 0) {
			return input.equalsIgnoreCase(iPodInput);
		}
		return false;
	}

	public DisplayType getDisplayTypeForInput(String input) {
		if (isIpodInput(input)) {
			return DisplayType.IPOD;
		}
		return getModel().getDisplayTypeForInput(input);
	}

	public boolean hasOptionGroup(OptionGroup group) {
		for (OptionType type : getModel().getSupportedOptions()) {
			if (type.getOptionGroup() == group) {
				return true;
			}
		}
		return false;
	}

	public boolean hasOption(OptionType optionType) {
		return getModel().getSupportedOptions().contains(optionType);
	}

	public IParameterConverter getSleepTransformer() {
		return new IParameterConverter() {
			public String convert(String s) {
				return getModel().getSleepTransformer().convert(s);
			}
		};
	}

	public boolean supportsDAB() {
		return area == ModelArea.Europe && getModel().supportsDAB();
	}

	private int currentReceiver = 0;
	private final Selection inputSelection = new Selection(
			AVRGeneric.DEFAULT_INPUTS);
	private final Selection surroundSelection = new Selection(
			AVRGeneric.SURROUND_MODES);
	private final Selection videoSelection = new Selection(
			AVRGeneric.DEFAULT_VIDEO_SELECT);

	private AVRXMLInfo xmlState;
	private volatile KnownDevice knownDevice;
	private final Context ctx;
	// geschrieben auch auf dem Hintergrund-Thread aus StatusAreaManager
	private volatile ModelArea area = ModelArea.Other;
	private IAVRModel model = new AVRGeneric();
	private final RenameService renameService;

}

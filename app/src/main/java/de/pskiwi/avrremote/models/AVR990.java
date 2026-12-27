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

// Originally generated.
// Hand edits are fine: once the file differs from what was generated, the
// generator leaves it alone. The hash is of what was generated.
// sha256 fa4e4c8f9b5583b58800e167c30963b1c537333fa9c9a6affcc02609498b9f96

package de.pskiwi.avrremote.models;

import java.util.EnumSet;
import java.util.Set;

import de.pskiwi.avrremote.core.OptionType;
import de.pskiwi.avrremote.core.OptionTypeBuilder;
import de.pskiwi.avrremote.core.Selection;
import de.pskiwi.avrremote.core.SelectionBuilder;
import de.pskiwi.avrremote.core.ZoneState.LevelType;

public final class AVR990 extends AbstractModel {

	private static final Set<LevelType> LEVELS = EnumSet.of(LevelType.BAS,
			LevelType.TRE, LevelType.LFE, LevelType.EFF, LevelType.DEL,
			LevelType.FL, LevelType.FR, LevelType.C, LevelType.SW, LevelType.SL,
			LevelType.SR, LevelType.SBL, LevelType.SB, LevelType.SBR,
			LevelType.FHL, LevelType.FHR);

	public Selection getInputSelection(ModelArea area) {
		final SelectionBuilder b = new SelectionBuilder();
		b.add("PHONO", "CD");
		if (area != ModelArea.NorthAmerica) {
			b.add("TUNER");
		}
		b.add("DVD", "HDP", "TV", "SAT/CBL", "VCR", "DVR", "V.AUX");
		if (area == ModelArea.NorthAmerica) {
			b.add("SIRIUS", "HDRADIO");
		}
		b.add("IPOD");
		if (area != ModelArea.Japan) {
			b.add("NET/USB");
		}
		if (area == ModelArea.NorthAmerica) {
			b.add("RHAPSODY");
		}
		if (area != ModelArea.Japan && area != ModelArea.China) {
			b.add("NAPSTER");
		}
		if (area != ModelArea.Japan) {
			b.add("IRADIO", "SERVER", "FAVORITES", "USB DIRECT");
		}
		b.add("USB");
		return b.create();
	}

	public Selection getSurroundSelection(ModelArea area) {
		final SelectionBuilder b = new SelectionBuilder();
		b.add("DIRECT", "PURE DIRECT", "STEREO", "STANDARD", "DOLBY DIGITAL",
				"DTS SURROUND", "7CH STEREO", "ROCK ARENA", "JAZZ CLUB",
				"MONO MOVIE", "MATRIX", "VIDEO GAME", "VIRTUAL");
		return b.create();
	}

	public Selection getVideoSelection(ModelArea area) {
		final SelectionBuilder b = new SelectionBuilder();
		b.add("DVD", "HDP", "TV", "SAT/CBL", "VCR", "DVR", "V.AUX", "SOURCE");
		return b.create();
	}

	public int getZoneCount() {
		return 2;
	}

	public String getName() {
		return "AVR-990";
	}

	@Override
	public Set<LevelType> getSupportedLevels() {
		return LEVELS;
	}

	@Override
	protected Set<OptionType> createSupportedOptions(OptionTypeBuilder builder) {
		// Only what the document lists; all() would claim the rest.
		builder.clear();
		builder.add(OptionType.AudioMode);
		builder.add(OptionType.MultiEQ);
		builder.add(OptionType.AudioRestorer);
		builder.add(OptionType.CinemaEQMode);
		builder.add(OptionType.SurroundBackSPMode);
		builder.add(OptionType.ToneControl);
		builder.add(OptionType.DRCSetting);
		builder.add(OptionType.ReferenceLevelOffset);
		builder.add(OptionType.DCOSetting);
		builder.add(OptionType.FrontSpeakerSetting);
		builder.add(OptionType.SleepSetting);
		builder.add(OptionType.VideoSelect);
		builder.add(OptionType.VideoMode);
		builder.add(OptionType.VideoResolution);
		builder.add(OptionType.HDMIVideoResolution);
		builder.add(OptionType.HDMIAudioOutputMode);
		builder.add(OptionType.DynamicVolume);
		builder.add(OptionType.DynamicVolumeSetting);
		return builder.get();
	}

	@Override
	public String getDelayCommand() {
		return "PSDELAY";
	}
}

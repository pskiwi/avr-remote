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
// sha256 ed5a4db47d4d0a60706651db2547200a9a1536a28c50e8502157654308e83f2e

package de.pskiwi.avrremote.models;

import java.util.EnumSet;
import java.util.Set;

import de.pskiwi.avrremote.core.IParameterConverter;
import de.pskiwi.avrremote.core.OptionType;
import de.pskiwi.avrremote.core.OptionTypeBuilder;
import de.pskiwi.avrremote.core.Selection;
import de.pskiwi.avrremote.core.SelectionBuilder;
import de.pskiwi.avrremote.core.ZoneState.LevelType;

public final class AVR4520 extends AbstractModel {

	private static final Set<LevelType> LEVELS = EnumSet.of(LevelType.BAS,
			LevelType.TRE, LevelType.LFE, LevelType.EFF, LevelType.DEL,
			LevelType.FL, LevelType.FR, LevelType.C, LevelType.SW, LevelType.SL,
			LevelType.SR, LevelType.SBL, LevelType.SB, LevelType.SBR,
			LevelType.FHL, LevelType.FHR, LevelType.FWL, LevelType.FWR);

	public Selection getInputSelection(ModelArea area) {
		final SelectionBuilder b = new SelectionBuilder();
		b.add("PHONO", "CD");
		if (area != ModelArea.NorthAmerica) {
			b.add("TUNER");
		}
		b.add("DVD", "BD", "TV", "SAT/CBL", "MPLAY", "GAME", "AUX1", "AUX2",
				"AUX3", "AUX4", "AUX5", "AUX6", "AUX7");
		if (area == ModelArea.NorthAmerica) {
			b.add("HDRADIO");
		}
		b.add("NET");
		if (area == ModelArea.NorthAmerica) {
			b.add("PANDORA", "SIRIUSXM");
		}
		if (area == ModelArea.Europe || area == ModelArea.NorthAmerica) {
			b.add("SPOTIFY");
		}
		if (area == ModelArea.Europe) {
			b.add("LASTFM");
		}
		b.add("FLICKR", "FAVORITES", "IRADIO", "SERVER", "USB/IPOD", "USB",
				"IPD", "IRP", "FVP");
		return b.create();
	}

	public Selection getSurroundSelection(ModelArea area) {
		final SelectionBuilder b = new SelectionBuilder();
		b.add("MOVIE", "MUSIC", "GAME", "DIRECT", "PURE DIRECT", "STEREO",
				"STANDARD", "DOLBY DIGITAL", "DTS SURROUND", "MCH STEREO",
				"WIDE SCREEN", "SUPER STADIUM", "ROCK ARENA", "JAZZ CLUB",
				"CLASSIC CONCERT", "MONO MOVIE", "MATRIX", "VIDEO GAME",
				"VIRTUAL");
		return b.create();
	}

	public Selection getVideoSelection(ModelArea area) {
		final SelectionBuilder b = new SelectionBuilder();
		b.add("DVD", "BD", "TV", "SAT/CBL", "MPLAY", "GAME", "AUX1", "AUX2",
				"AUX3", "AUX4", "AUX5", "AUX6", "AUX7", "CD", "SOURCE");
		return b.create();
	}

	public int getZoneCount() {
		return 4;
	}

	public String getName() {
		return "AVR-4520";
	}

	@Override
	public boolean needVolumeAdjust() {
		return false;
	}

	@Override
	public Set<LevelType> getSupportedLevels() {
		return LEVELS;
	}

	@Override
	public DynamicEQOnOff getDynamicEQOnOff() {
		return DynamicEQOnOff.DYN_EQ;
	}

	@Override
	public DynamicEQMode getDynamicEQMode() {
		return DynamicEQMode.DYN_VOL_HEV;
	}

	@Override
	protected Set<OptionType> createSupportedOptions(OptionTypeBuilder builder) {
		// Only what the document lists; all() would claim the rest.
		builder.clear();
		builder.add(OptionType.AudioMode);
		builder.add(OptionType.MultiEQ);
		builder.add(OptionType.AudioRestorer);
		builder.add(OptionType.CinemaEQMode);
		builder.add(OptionType.ToneControl);
		builder.add(OptionType.DRCSetting);
		builder.add(OptionType.ReferenceLevelOffset);
		builder.add(OptionType.FrontSpeakerSetting);
		builder.add(OptionType.SleepSetting);
		builder.add(OptionType.VideoSelect);
		builder.add(OptionType.VideoMode);
		builder.add(OptionType.HDMIMonitor);
		builder.add(OptionType.VideoResolution);
		builder.add(OptionType.HDMIVideoResolution);
		builder.add(OptionType.HDMIAudioOutputMode);
		builder.add(OptionType.DynamicVolume);
		builder.add(OptionType.DynamicVolumeSetting);
		return builder.get();
	}

	@Override
	public IParameterConverter getSleepTransformer() {
		return LEEDING_ZERO_SLEEP_TRANSFORMER;
	}

	@Override
	public String getTunerPresetPrefix() {
		return "0";
	}

	@Override
	public String getDelayCommand() {
		return "PSDELAY";
	}
}

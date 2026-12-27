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

import java.util.ArrayList;
import java.util.List;

/**
 * Ein {@link ModelConfigurator} ohne Context für Tests in anderen Paketen; der
 * Konstruktor und der Setter dafür sind package-private.
 */
public final class TestModelConfigurator {

	private TestModelConfigurator() {
	}

	public static ModelConfigurator create(IAVRModel model) {
		return new ModelConfigurator(model);
	}

	public static void setModel(ModelConfigurator configurator, IAVRModel model) {
		configurator.setModel(model);
	}

	/** Jedes Modell aus der Liste, so wie die App es auflöst. */
	public static List<IAVRModel> allModels() throws Exception {
		final List<IAVRModel> ret = new ArrayList<>();
		for (String name : ModelConfiguratorTest.readModelNames()) {
			ret.add(ModelConfigurator.createModel(name));
		}
		return ret;
	}
}

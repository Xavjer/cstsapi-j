package esa.egos.csts.api.parameters.impl;

import esa.egos.csts.api.oids.ObjectIdentifier;
import esa.egos.csts.api.procedures.IProcedure;

/**
 * A read-only procedure parameter with an integer value that the procedure
 * itself maintains, such as the data unit counters of the Forward Frame
 * procedures (922.3-B-1, 4.8 and 5.8). Readable through the Information Query
 * procedure like a configuration parameter; its changes notify no
 * configuration change.
 */
public class ReadOnlyIntegerParameter extends IntegerConfigurationParameter {

	/**
	 * @param identifier the Object Identifier
	 * @param procedure  the procedure that maintains it
	 * @param value      the initial value
	 */
	public ReadOnlyIntegerParameter(ObjectIdentifier identifier, IProcedure procedure, long value) {
		super(identifier, true, false, procedure, value);
	}

	/**
	 * @return the value after adding one
	 */
	public synchronized long increment() {
		long value = getValue() + 1;
		update(value);
		return value;
	}

	/**
	 * Sets the value without notifying a configuration change.
	 * 
	 * @param value the new value
	 */
	public void reset(long value) {
		update(value);
	}
}

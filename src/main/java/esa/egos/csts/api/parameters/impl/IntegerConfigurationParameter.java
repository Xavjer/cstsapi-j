package esa.egos.csts.api.parameters.impl;

import esa.egos.csts.api.enumerations.ParameterQualifier;
import esa.egos.csts.api.enumerations.ParameterType;
import esa.egos.csts.api.exceptions.ConfigurationParameterNotModifiableException;
import esa.egos.csts.api.oids.ObjectIdentifier;
import esa.egos.csts.api.parameters.AbstractConfigurationParameter;
import esa.egos.csts.api.procedures.IProcedure;

/**
 * This class represents a Procedure Configuration Parameter which configures a
 * single integer value.
 */
public class IntegerConfigurationParameter extends AbstractConfigurationParameter {

	private long value;

	/**
	 * Instantiates a new Integer Configuration Parameter without configuring its
	 * value.
	 * 
	 * @param identifier            the Object Identifier
	 * @param readable              whether if this instance is readable
	 * @param dynamicallyModifiable whether if this instance is dynamically
	 *                              modifiable
	 * @param procedure             the Procedure being configured
	 */
	public IntegerConfigurationParameter(ObjectIdentifier identifier, boolean readable, boolean dynamicallyModifiable,
			IProcedure procedure) {
		super(identifier, readable, dynamicallyModifiable, procedure);
	}

	/**
	 * Instantiates a new Integer Configuration Parameter and configures its value.
	 * 
	 * @param identifier            the Object Identifier
	 * @param readable              whether if this instance is readable
	 * @param dynamicallyModifiable whether if this instance is dynamically
	 *                              modifiable
	 * @param procedure             the Procedure being configured
	 * @param value                 the initial value
	 */
	public IntegerConfigurationParameter(ObjectIdentifier identifier, boolean readable, boolean dynamicallyModifiable,
			IProcedure procedure, long value) {
		super(identifier, readable, dynamicallyModifiable, procedure);
		this.value = value;
		setConfigured(true);
	}

	/**
	 * Returns the value.
	 * 
	 * @return the value
	 */
	public long getValue() {
		return value;
	}

	/**
	 * Initializes the value, if the Configuration Parameter has not been
	 * configured.
	 * 
	 * @param value the initial value
	 */
	public synchronized void initializeValue(long value) {
		if (!isConfigured()) {
			this.value = value;
			setConfigured(true);
		}
	}

	/**
	 * Changes the value maintained by the procedure itself, without the checks and
	 * the change notification of {@link #setValue(long)}: for a procedure that
	 * changes several parameters at once and notifies the change itself.
	 * 
	 * @param value the new value
	 */
	public synchronized void update(long value) {
		this.value = value;
		setConfigured(true);
	}

	/**
	 * Sets the value.
	 * 
	 * @param value the value
	 */
	public synchronized void setValue(long value) {
		if (procedureIsBound() && !isDynamicallyModifiable()) {
			throw new ConfigurationParameterNotModifiableException();
		}
		this.value = value;
		setChanged();
		notifyObservers(value);
	}

	@Override
	public QualifiedParameter toQualifiedParameter() {
		QualifiedParameter qualifiedParameter = new QualifiedParameter(getName());
		qualifiedParameter.getQualifiedValues().add(toQualifiedValues());
		return qualifiedParameter;
	}

	/**
	 * Returns this Configuration Parameter as Qualified Values for usage in a
	 * Qualified Parameter or Event Value.
	 * 
	 * @return this Configuration Parameter as Qualified Values
	 */
	public QualifiedValues toQualifiedValues() {
		QualifiedValues qualifiedValue = new QualifiedValues(ParameterQualifier.VALID);
		ParameterValue parameterValue = new ParameterValue(ParameterType.UNSIGNED_INTEGER);
		parameterValue.getIntegerParameterValues().add(value);
		qualifiedValue.getParameterValues().add(parameterValue);
		// C6: the parameter's own type in issue 2 (F3.16)
		return qualifiedValue.setIssue2Value(Issue2ParameterValues.ofInteger(getOid(), value));
	}

}

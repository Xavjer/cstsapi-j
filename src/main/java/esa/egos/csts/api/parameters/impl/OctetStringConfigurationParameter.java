package esa.egos.csts.api.parameters.impl;

import java.util.Arrays;

import com.beanit.jasn1.ber.types.BerOctetString;

import esa.egos.csts.api.enumerations.ParameterQualifier;
import esa.egos.csts.api.enumerations.ParameterType;
import esa.egos.csts.api.exceptions.ConfigurationParameterNotModifiableException;
import esa.egos.csts.api.oids.ObjectIdentifier;
import esa.egos.csts.api.parameters.AbstractConfigurationParameter;
import esa.egos.csts.api.procedures.IProcedure;

/**
 * A procedure configuration parameter holding an octet string, for instance
 * the authorized GVCID and the GVCID bit mask of the Forward Frame procedures
 * (922.3-B-1, OCTET STRING (SIZE (4))). In framework issue 2 the value is the
 * OCTET STRING embedded under the parameter's Published Identifier.
 */
public class OctetStringConfigurationParameter extends AbstractConfigurationParameter {

	private byte[] value;

	/**
	 * @param identifier            the Object Identifier
	 * @param readable              whether it is readable
	 * @param dynamicallyModifiable whether it is dynamically modifiable
	 * @param procedure             the procedure it configures
	 */
	public OctetStringConfigurationParameter(ObjectIdentifier identifier, boolean readable,
			boolean dynamicallyModifiable, IProcedure procedure) {
		super(identifier, readable, dynamicallyModifiable, procedure);
	}

	/**
	 * @return a copy of the value, null before it is configured
	 */
	public synchronized byte[] getValue() {
		return value == null ? null : value.clone();
	}

	/**
	 * Initializes the value, if the parameter has not been configured.
	 * 
	 * @param value the initial value
	 */
	public synchronized void initializeValue(byte[] value) {
		if (!isConfigured()) {
			this.value = value.clone();
			setConfigured(true);
		}
	}

	/**
	 * Sets the value.
	 * 
	 * @param value the value
	 */
	public synchronized void setValue(byte[] value) {
		if (procedureIsBound() && !isDynamicallyModifiable()) {
			throw new ConfigurationParameterNotModifiableException();
		}
		this.value = value.clone();
		setConfigured(true);
		setChanged();
		notifyObservers(this.value);
	}

	@Override
	public QualifiedParameter toQualifiedParameter() {
		QualifiedParameter qualifiedParameter = new QualifiedParameter(getName());
		qualifiedParameter.getQualifiedValues().add(toQualifiedValues());
		return qualifiedParameter;
	}

	/**
	 * @return this parameter as qualified values
	 */
	public synchronized QualifiedValues toQualifiedValues() {
		QualifiedValues qualifiedValues = new QualifiedValues(ParameterQualifier.VALID);
		ParameterValue parameterValue = new ParameterValue(ParameterType.OCTET_STRING);
		parameterValue.getOctetStringParameterValues().add(value.clone());
		qualifiedValues.getParameterValues().add(parameterValue);
		return qualifiedValues.setIssue2Value(Issue2ParameterValues.of(getOid(), new BerOctetString(value.clone())));
	}

	@Override
	public String toString() {
		return "OctetStringConfigurationParameter [" + super.toString() + ", value=" + Arrays.toString(value) + "]";
	}
}

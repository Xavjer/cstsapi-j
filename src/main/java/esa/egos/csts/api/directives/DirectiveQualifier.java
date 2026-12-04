package esa.egos.csts.api.directives;

import esa.egos.csts.api.extensions.EmbeddedData;
import esa.egos.csts.api.functionalresources.FunctionalResourceName;
import esa.egos.csts.api.procedures.impl.ProcedureInstanceIdentifier;

public class DirectiveQualifier {

	private final DirectiveQualifierType type;

	private final ProcedureInstanceIdentifier procedureInstanceIdentifier;

	// issue 1 qualifies a functional resource directive with the instance
	// number, issue 2 with the FunctionalResourceName (type and instance)
	private final int functionalResourceInstanceNumber;

	private final FunctionalResourceName functionalResourceName;

	private DirectiveQualifierValues values;

	private EmbeddedData extension;
	
	public DirectiveQualifier(DirectiveQualifierValuesType valuesType) {
		this.type = DirectiveQualifierType.LOCAL_PROCEDURE_DIRECTIVE_QUALIFIER;
		procedureInstanceIdentifier = null;
		functionalResourceInstanceNumber = -1;
		functionalResourceName = null;
		values = new DirectiveQualifierValues(valuesType);
		extension = null;
	}

	public DirectiveQualifier(ProcedureInstanceIdentifier procedureInstanceIdentifier,
			DirectiveQualifierValuesType valuesType) {
		this.type = DirectiveQualifierType.SERVICE_PROCEDURE_DIRECTIVE_QUALIFIER;
		this.procedureInstanceIdentifier = procedureInstanceIdentifier;
		functionalResourceInstanceNumber = -1;
		functionalResourceName = null;
		values = new DirectiveQualifierValues(valuesType);
		extension = null;
	}

	public DirectiveQualifier(int functionalResourceInstanceNumber, DirectiveQualifierValuesType valuesType) {
		this.type = DirectiveQualifierType.FUNCTIONAL_RESOURCE_DIRECTIVE_QUALIFIER;
		this.procedureInstanceIdentifier = null;
		this.functionalResourceInstanceNumber = functionalResourceInstanceNumber;
		this.functionalResourceName = null;
		values = new DirectiveQualifierValues(valuesType);
		extension = null;
	}

	/**
	 * A directive for a functional resource instance, named as framework issue 2
	 * requires (921.1-B-2, 3.12); valid for issue 1 as well, which uses the
	 * instance number only.
	 * 
	 * @param functionalResourceName the functional resource instance
	 * @param valuesType             the kind of qualifier values
	 */
	public DirectiveQualifier(FunctionalResourceName functionalResourceName, DirectiveQualifierValuesType valuesType) {
		this.type = DirectiveQualifierType.FUNCTIONAL_RESOURCE_DIRECTIVE_QUALIFIER;
		this.procedureInstanceIdentifier = null;
		this.functionalResourceInstanceNumber = functionalResourceName.getInstanceNumber();
		this.functionalResourceName = functionalResourceName;
		values = new DirectiveQualifierValues(valuesType);
		extension = null;
	}

	public DirectiveQualifier(EmbeddedData extension) {
		this.type = DirectiveQualifierType.EXTENDED;
		procedureInstanceIdentifier = null;
		functionalResourceInstanceNumber = -1;
		functionalResourceName = null;
		values = null;
		this.extension = extension;
	}
	
	public DirectiveQualifierType getType() {
		return type;
	}

	public ProcedureInstanceIdentifier getProcedureInstanceIdentifier() {
		return procedureInstanceIdentifier;
	}

	/**
	 * @return the functional resource instance of an issue 2 directive, or of
	 *         an issue 1 directive created with its name; null otherwise
	 */
	public FunctionalResourceName getFunctionalResourceName() {
		return functionalResourceName;
	}

	public int getFunctionalResourceInstanceNumber() {
		return functionalResourceInstanceNumber;
	}

	public DirectiveQualifierValues getValues() {
		return values;
	}

	public void setValues(DirectiveQualifierValues values) {
		this.values = values;
	}
	
	public EmbeddedData getExtension() {
		return extension;
	}
	
	public void setExtension(EmbeddedData extension) {
		this.extension = extension;
	}
	
	public b1.ccsds.csts.common.operations.pdus.ExecuteDirectiveInvocation.DirectiveQualifier encode(b1.ccsds.csts.common.operations.pdus.ExecuteDirectiveInvocation.DirectiveQualifier directiveQualifier ) {

		switch (type) {
		case LOCAL_PROCEDURE_DIRECTIVE_QUALIFIER:
			directiveQualifier.setLocalProcDirQualifier(values.encode(new b1.ccsds.csts.common.operations.pdus.DirectiveQualifierValues()));
			break;
		case SERVICE_PROCEDURE_DIRECTIVE_QUALIFIER:
			b1.ccsds.csts.common.operations.pdus.ExecuteDirectiveInvocation.DirectiveQualifier.ServiceProcDirQualifier serviceProcDirQualifier = 
				new b1.ccsds.csts.common.operations.pdus.ExecuteDirectiveInvocation.DirectiveQualifier.ServiceProcDirQualifier();
			serviceProcDirQualifier.setProcedureInstanceId(procedureInstanceIdentifier.encode(
					new b1.ccsds.csts.common.types.ProcedureInstanceId()));
			serviceProcDirQualifier.setServiceProcDirQualifierValues(values.encode(new b1.ccsds.csts.common.operations.pdus.DirectiveQualifierValues()));
			directiveQualifier.setServiceProcDirQualifier(serviceProcDirQualifier);
			break;
		case FUNCTIONAL_RESOURCE_DIRECTIVE_QUALIFIER:
			b1.ccsds.csts.common.operations.pdus.ExecuteDirectiveInvocation.DirectiveQualifier.FunctResourceDirQualifier functResourceDirQualifier = 
				new b1.ccsds.csts.common.operations.pdus.ExecuteDirectiveInvocation.DirectiveQualifier.FunctResourceDirQualifier();
			functResourceDirQualifier.setFunctResourceInstanceNumber(new b1.ccsds.csts.common.types.FunctionalResourceInstanceNumber(functionalResourceInstanceNumber));
			functResourceDirQualifier.setFunctionalResourceQualifiers(values.encode(new b1.ccsds.csts.common.operations.pdus.DirectiveQualifierValues()));
			directiveQualifier.setFunctResourceDirQualifier(functResourceDirQualifier);
			break;
		case EXTENDED:
			directiveQualifier.setDirectiveQualifierExtension(extension.encode(
					new b1.ccsds.csts.common.types.Embedded()));
			break;
		}
		return directiveQualifier;
	}
	
	public b2.ccsds.csts.common.operations.pdus.ExecuteDirectiveInvocation.DirectiveQualifier encode(b2.ccsds.csts.common.operations.pdus.ExecuteDirectiveInvocation.DirectiveQualifier directiveQualifier ) {

		switch (type) {
		case LOCAL_PROCEDURE_DIRECTIVE_QUALIFIER:
			directiveQualifier.setLocalProcDirQualifier(values.encode(new b2.ccsds.csts.common.operations.pdus.DirectiveQualifierValues()));
			break;
		case SERVICE_PROCEDURE_DIRECTIVE_QUALIFIER:
			b2.ccsds.csts.common.operations.pdus.ExecuteDirectiveInvocation.DirectiveQualifier.ServiceProcDirQualifier serviceProcDirQualifier = 
				new b2.ccsds.csts.common.operations.pdus.ExecuteDirectiveInvocation.DirectiveQualifier.ServiceProcDirQualifier();
			serviceProcDirQualifier.setTargetProcedureName(procedureInstanceIdentifier.encode(
					new b2.ccsds.csts.common.types.ProcedureName()));
			serviceProcDirQualifier.setServiceProcDirQualifierValues(values.encode(new b2.ccsds.csts.common.operations.pdus.DirectiveQualifierValues()));
			directiveQualifier.setServiceProcDirQualifier(serviceProcDirQualifier);
			break;
		case FUNCTIONAL_RESOURCE_DIRECTIVE_QUALIFIER:
			b2.ccsds.csts.common.operations.pdus.ExecuteDirectiveInvocation.DirectiveQualifier.FunctResourceDirQualifier functResourceDirQualifier = 
				new b2.ccsds.csts.common.operations.pdus.ExecuteDirectiveInvocation.DirectiveQualifier.FunctResourceDirQualifier();
			// C21: issue 2 names the resource by type and instance; the type was
			// never set and the encoder failed
			if (functionalResourceName == null) {
				throw new IllegalStateException("A functional resource directive of framework issue 2 needs the "
						+ "functional resource type: create the qualifier with a FunctionalResourceName");
			}
			functResourceDirQualifier.setFunctResourceName(
					functionalResourceName.encode(new b2.ccsds.csts.common.types.FunctionalResourceName()));
			functResourceDirQualifier.setFunctionalResourceQualifiers(values.encode(new b2.ccsds.csts.common.operations.pdus.DirectiveQualifierValues()));
			directiveQualifier.setFunctResourceDirQualifier(functResourceDirQualifier);
			break;
		case EXTENDED:
			directiveQualifier.setDirectiveQualifierExtension(extension.encode(
					new b2.ccsds.csts.common.types.Embedded()));
			break;
		}
		return directiveQualifier;
	}
	


	public static DirectiveQualifier decode(b1.ccsds.csts.common.operations.pdus.ExecuteDirectiveInvocation.DirectiveQualifier qualifier) {
		DirectiveQualifier directiveQualifier = null;
		if (qualifier.getLocalProcDirQualifier() != null) {
			if (qualifier.getLocalProcDirQualifier().getNoQualifierValues() != null) {
				directiveQualifier = new DirectiveQualifier(DirectiveQualifierValuesType.NO_QUALIFIER_VALUES);
			} else if (qualifier.getLocalProcDirQualifier().getParameterlessValues() != null) {
				directiveQualifier = new DirectiveQualifier(DirectiveQualifierValuesType.PARAMETERLESS_VALUES);
			} else if (qualifier.getLocalProcDirQualifier().getSequenceOfParamIdsAndValues()!= null) {
				directiveQualifier = new DirectiveQualifier(DirectiveQualifierValuesType.SEQUENCE_OF_PARAMETER_IDS_AND_VALUES);
			}
			directiveQualifier.setValues(DirectiveQualifierValues.decode(qualifier.getLocalProcDirQualifier()));
		} else if (qualifier.getServiceProcDirQualifier() != null) {
			ProcedureInstanceIdentifier pid = ProcedureInstanceIdentifier.decode(qualifier.getServiceProcDirQualifier().getProcedureInstanceId());
			if (qualifier.getServiceProcDirQualifier().getServiceProcDirQualifierValues().getNoQualifierValues() != null) {
				directiveQualifier = new DirectiveQualifier(pid, DirectiveQualifierValuesType.NO_QUALIFIER_VALUES);
			} else if (qualifier.getServiceProcDirQualifier().getServiceProcDirQualifierValues().getParameterlessValues() != null) {
				directiveQualifier = new DirectiveQualifier(pid, DirectiveQualifierValuesType.PARAMETERLESS_VALUES);
			} else if (qualifier.getServiceProcDirQualifier().getServiceProcDirQualifierValues().getSequenceOfParamIdsAndValues()!= null) {
				directiveQualifier = new DirectiveQualifier(pid, DirectiveQualifierValuesType.SEQUENCE_OF_PARAMETER_IDS_AND_VALUES);
			}
			directiveQualifier.setValues(DirectiveQualifierValues.decode(qualifier.getServiceProcDirQualifier().getServiceProcDirQualifierValues()));
		} else if (qualifier.getFunctResourceDirQualifier() != null) {
			int instanceNumber = qualifier.getFunctResourceDirQualifier().getFunctResourceInstanceNumber().intValue();
			if (qualifier.getFunctResourceDirQualifier().getFunctionalResourceQualifiers().getNoQualifierValues() != null) {
				directiveQualifier = new DirectiveQualifier(instanceNumber, DirectiveQualifierValuesType.NO_QUALIFIER_VALUES);
			} else if (qualifier.getFunctResourceDirQualifier().getFunctionalResourceQualifiers().getParameterlessValues() != null) {
				directiveQualifier = new DirectiveQualifier(instanceNumber, DirectiveQualifierValuesType.PARAMETERLESS_VALUES);
			} else if (qualifier.getFunctResourceDirQualifier().getFunctionalResourceQualifiers().getSequenceOfParamIdsAndValues()!= null) {
				directiveQualifier = new DirectiveQualifier(instanceNumber, DirectiveQualifierValuesType.SEQUENCE_OF_PARAMETER_IDS_AND_VALUES);
			}
			directiveQualifier.setValues(DirectiveQualifierValues.decode(qualifier.getFunctResourceDirQualifier().getFunctionalResourceQualifiers()));
		} else if (qualifier.getDirectiveQualifierExtension() != null) {
			directiveQualifier = new DirectiveQualifier(EmbeddedData.decode(qualifier.getDirectiveQualifierExtension()));
		}
		
		return directiveQualifier;
	}
	
	public static DirectiveQualifier decode(b2.ccsds.csts.common.operations.pdus.ExecuteDirectiveInvocation.DirectiveQualifier qualifier) {
		DirectiveQualifier directiveQualifier = null;
		if (qualifier.getLocalProcDirQualifier() != null) {
			if (qualifier.getLocalProcDirQualifier().getNoQualifierValues() != null) {
				directiveQualifier = new DirectiveQualifier(DirectiveQualifierValuesType.NO_QUALIFIER_VALUES);
			} else if (qualifier.getLocalProcDirQualifier().getParameterlessValues() != null) {
				directiveQualifier = new DirectiveQualifier(DirectiveQualifierValuesType.PARAMETERLESS_VALUES);
			} else if (qualifier.getLocalProcDirQualifier().getSequenceOfParamIdsAndValues()!= null) {
				directiveQualifier = new DirectiveQualifier(DirectiveQualifierValuesType.SEQUENCE_OF_PARAMETER_IDS_AND_VALUES);
			}
			directiveQualifier.setValues(DirectiveQualifierValues.decode(qualifier.getLocalProcDirQualifier()));
		} else if (qualifier.getServiceProcDirQualifier() != null) {
			ProcedureInstanceIdentifier pid = ProcedureInstanceIdentifier.decode(qualifier.getServiceProcDirQualifier().getTargetProcedureName());
			if (qualifier.getServiceProcDirQualifier().getServiceProcDirQualifierValues().getNoQualifierValues() != null) {
				directiveQualifier = new DirectiveQualifier(pid, DirectiveQualifierValuesType.NO_QUALIFIER_VALUES);
			} else if (qualifier.getServiceProcDirQualifier().getServiceProcDirQualifierValues().getParameterlessValues() != null) {
				directiveQualifier = new DirectiveQualifier(pid, DirectiveQualifierValuesType.PARAMETERLESS_VALUES);
			} else if (qualifier.getServiceProcDirQualifier().getServiceProcDirQualifierValues().getSequenceOfParamIdsAndValues()!= null) {
				directiveQualifier = new DirectiveQualifier(pid, DirectiveQualifierValuesType.SEQUENCE_OF_PARAMETER_IDS_AND_VALUES);
			}
			directiveQualifier.setValues(DirectiveQualifierValues.decode(qualifier.getServiceProcDirQualifier().getServiceProcDirQualifierValues()));
		} else if (qualifier.getFunctResourceDirQualifier() != null) {
			FunctionalResourceName name = FunctionalResourceName.decode(qualifier.getFunctResourceDirQualifier().getFunctResourceName());
			if (qualifier.getFunctResourceDirQualifier().getFunctionalResourceQualifiers().getNoQualifierValues() != null) {
				directiveQualifier = new DirectiveQualifier(name, DirectiveQualifierValuesType.NO_QUALIFIER_VALUES);
			} else if (qualifier.getFunctResourceDirQualifier().getFunctionalResourceQualifiers().getParameterlessValues() != null) {
				directiveQualifier = new DirectiveQualifier(name, DirectiveQualifierValuesType.PARAMETERLESS_VALUES);
			} else if (qualifier.getFunctResourceDirQualifier().getFunctionalResourceQualifiers().getSequenceOfParamIdsAndValues()!= null) {
				directiveQualifier = new DirectiveQualifier(name, DirectiveQualifierValuesType.SEQUENCE_OF_PARAMETER_IDS_AND_VALUES);
			}
			directiveQualifier.setValues(DirectiveQualifierValues.decode(qualifier.getFunctResourceDirQualifier().getFunctionalResourceQualifiers()));
		} else if (qualifier.getDirectiveQualifierExtension() != null) {
			directiveQualifier = new DirectiveQualifier(EmbeddedData.decode(qualifier.getDirectiveQualifierExtension()));
		}
		
		return directiveQualifier;
	}
	
	
}

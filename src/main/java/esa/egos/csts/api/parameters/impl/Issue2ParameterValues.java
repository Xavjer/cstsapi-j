package esa.egos.csts.api.parameters.impl;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.LongFunction;

import com.beanit.jasn1.ber.ReverseByteArrayOutputStream;
import com.beanit.jasn1.ber.types.BerType;

import b2.ccsds.csts.common.types.BufferSize;
import b2.ccsds.csts.common.types.DeliveryLatencyLimit;
import b2.ccsds.csts.common.types.DeliveryMode;
import b2.ccsds.csts.common.types.IntPos;
import b2.ccsds.csts.common.types.ProcessingLatencyLimit;
import esa.egos.csts.api.enumerations.ParameterQualifier;
import esa.egos.csts.api.extensions.EmbeddedData;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.oids.ObjectIdentifier;

/**
 * Values of procedure configuration parameters in framework issue 2. There a
 * parameter value is an EMBEDDED PDV whose syntax is the Published Identifier of
 * the parameter and whose data is the BER encoding of the parameter's type
 * (921.1-B-2, C2.3 and F3.16). Issue 1 has the generic TypeAndValue instead,
 * which the configuration parameters keep for it.
 * <p>
 * Before, issue 2 parameter values were left empty and the GET return or cyclic
 * report failed to encode (NullPointerException in the provider's thread,
 * the user waited in vain): C6.
 */
public final class Issue2ParameterValues
{
    /** The integer types of F3.16 by parameter, INTEGER and ENUMERATED differ in their tag */
    private static final Map<ObjectIdentifier, LongFunction<BerType>> INTEGER_TYPES = new HashMap<>();

    static
    {
        INTEGER_TYPES.put(OIDs.pBDDreturnBufferSize, BufferSize::new);
        INTEGER_TYPES.put(OIDs.pBDDdeliveryLatencyLimit, DeliveryLatencyLimit::new);
        INTEGER_TYPES.put(OIDs.pBDDdeliveryMode, DeliveryMode::new);
        INTEGER_TYPES.put(OIDs.pBDPdataTransferMode, b2.ccsds.csts.common.types.DataTransferMode::new);
        INTEGER_TYPES.put(OIDs.pBDPmaxForwardBufferSize, BufferSize::new);
        INTEGER_TYPES.put(OIDs.pBDPprocessingLatencyLimit, ProcessingLatencyLimit::new);
        INTEGER_TYPES.put(OIDs.pCRminimumAllowedDeliveryCycle, IntPos::new);
        INTEGER_TYPES.put(OIDs.pDPinputQueueSize, BufferSize::new);
        // 922.3-B-1 annex F
        for (ObjectIdentifier length : new ObjectIdentifier[] { OIDs.pSCFDPmaxFrameLen, OIDs.pSCFDPminFrameLen,
                                                                OIDs.pBFDPmaxFrameLen, OIDs.pBFDPminFrameLen })
        {
            INTEGER_TYPES.put(length, IntPos::new);
        }
        for (ObjectIdentifier counter : new ObjectIdentifier[] { OIDs.pSCFDPnumberDataUnitsRcvd,
                                                                 OIDs.pSCFDPnumberDataUnitsToProcessing,
                                                                 OIDs.pSCFDPnumberDataUnitsProcessed,
                                                                 OIDs.pBFDPnumberDataUnitsRcvd,
                                                                 OIDs.pBFDPnumberDataUnitsToProcessing,
                                                                 OIDs.pBFDPnumberDataUnitsProcessed })
        {
            INTEGER_TYPES.put(counter, b2.ccsds.csts.common.types.IntUnsigned::new);
        }
        INTEGER_TYPES.put(OIDs.pMTEenableThrowEvent,
                          b2.ccsds.forward.frame.service.procedure.parameters.events.directives.PMTEenableThrowEventType::new);
    }

    /** The integer set types of the services by parameter */
    private static final Map<ObjectIdentifier, Function<long[], BerType>> INTEGER_SET_TYPES = new HashMap<>();

    static
    {
        // 922.2-B-2 annex E: SET OF TrackingDataType
        INTEGER_SET_TYPES.put(OIDs.pBTDMDtrackingDataTypes, values -> {
            b2.ccsds.tracking.data.service.procedure.parameters.events.directives.PBTDMDtrackingDataTypesType set =
                new b2.ccsds.tracking.data.service.procedure.parameters.events.directives.PBTDMDtrackingDataTypesType();
            for (long v : values)
            {
                set.getTrackingDataType()
                    .add(new b2.ccsds.tracking.data.service.procedure.parameters.events.directives.TrackingDataType(v));
            }
            return set;
        });
    }

    private Issue2ParameterValues()
    {
    }

    /**
     * @param parameter the Published Identifier of a parameter holding a set of
     *                  integers
     * @param values    its values
     * @return the issue 2 value, null if no service defines such a parameter
     */
    static EmbeddedData ofIntegerSet(ObjectIdentifier parameter, long[] values)
    {
        Function<long[], BerType> type = INTEGER_SET_TYPES.get(parameter);
        return type == null || values == null ? null : of(parameter, type.apply(values));
    }

    /**
     * @param parameter the Published Identifier of an integer parameter
     * @param value     its value
     * @return the issue 2 value, null if F3.16 defines no such integer parameter
     */
    static EmbeddedData ofInteger(ObjectIdentifier parameter, long value)
    {
        LongFunction<BerType> type = INTEGER_TYPES.get(parameter);
        return type == null ? null : of(parameter, type.apply(value));
    }

    /**
     * @param parameter the Published Identifier of the parameter
     * @param value     the value as the parameter's ASN.1 type
     * @return the issue 2 value
     */
    public static EmbeddedData of(ObjectIdentifier parameter, BerType value)
    {
        try (ReverseByteArrayOutputStream os = new ReverseByteArrayOutputStream(64, true))
        {
            value.encode(os);
            return EmbeddedData.of(parameter, os.getArray());
        }
        catch (IOException e)
        {
            throw new UncheckedIOException("Cannot encode the value of " + parameter, e);
        }
    }

    /**
     * @param value the issue 2 value, null for none
     * @return the qualified values of a parameter in issue 2, null if there is
     *         no issue 2 value
     */
    static List<QualifiedValues> qualified(EmbeddedData value)
    {
        if (value == null)
        {
            return null;
        }
        return Collections.singletonList(new QualifiedValues(ParameterQualifier.VALID).setIssue2Value(value));
    }
}

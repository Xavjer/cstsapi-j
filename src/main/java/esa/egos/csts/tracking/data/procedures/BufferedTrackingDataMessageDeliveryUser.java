package esa.egos.csts.tracking.data.procedures;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.EnumSet;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

import esa.egos.csts.api.enumerations.CstsResult;
import esa.egos.csts.api.enumerations.OperationResult;
import esa.egos.csts.api.enumerations.OperationType;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.extensions.EmbeddedData;
import esa.egos.csts.api.operations.IConfirmedOperation;
import esa.egos.csts.api.parameters.impl.ParameterValue;
import esa.egos.csts.api.parameters.impl.QualifiedParameter;
import esa.egos.csts.api.procedures.buffereddatadelivery.BufferedDataDeliveryUser;
import esa.egos.csts.api.procedures.impl.ProcedureType;
import esa.egos.csts.api.types.Time;

/**
 * User side of the Buffered Tracking Data Message Delivery procedure (CCSDS
 * 922.2-B-2, section 4). The TDM header of a positive START return is
 * available from {@link #getTdmHeader()} when the application is informed of
 * the return; the atomic segments arrive as TRANSFER-DATA with the segment as
 * opaque data.
 */
public class BufferedTrackingDataMessageDeliveryUser extends BufferedDataDeliveryUser
    implements IBufferedTrackingDataMessageDelivery
{
    private static final Logger LOG = Logger.getLogger(BufferedTrackingDataMessageDeliveryUser.class.getName());

    /** The procedure type */
    public static final ProcedureType buffTrkDataMsgDel = ProcedureType.of(OIDs.buffTrkDataMsgDel);

    private volatile String tdmHeader;

    @Override
    public ProcedureType getType()
    {
        return buffTrkDataMsgDel;
    }

    @Override
    public String getTdmHeader()
    {
        return this.tdmHeader;
    }

    /**
     * The user learns the tracking data types through the Information Query
     * procedure (parameter pBTDMDtrackingDataTypes); this procedure does not
     * hold them.
     *
     * @return an empty set
     */
    @Override
    public Set<TrackingDataType> getTrackingDataTypes()
    {
        return EnumSet.noneOf(TrackingDataType.class);
    }

    /**
     * Reads the tracking data types from a GET return of the Information Query
     * procedure: the integer values of framework issue 1 or the embedded
     * PBTDMDtrackingDataTypesType of issue 2.
     *
     * @param parameter the qualified parameter pBTDMDtrackingDataTypes
     * @return the tracking data types, empty if the value is not valid
     */
    public static Set<TrackingDataType> trackingDataTypes(QualifiedParameter parameter)
    {
        if (!OIDs.pBTDMDtrackingDataTypes.equals(parameter.getName().getOid()))
        {
            throw new IllegalArgumentException("Not the tracking data types: " + parameter.getName());
        }
        Set<TrackingDataType> types = EnumSet.noneOf(TrackingDataType.class);
        if (parameter.getQualifiedValues().isEmpty() || parameter.getQualifiedValues().get(0).getParameterValues().isEmpty())
        {
            return types;
        }
        ParameterValue value = parameter.getQualifiedValues().get(0).getParameterValues().get(0);
        EmbeddedData embedded = value.getExtended();
        if (embedded == null)
        {
            value.getIntegerParameterValues().forEach(code -> types.add(TrackingDataType.of(code)));
            return types;
        }
        b2.ccsds.tracking.data.service.procedure.parameters.events.directives.PBTDMDtrackingDataTypesType set =
            new b2.ccsds.tracking.data.service.procedure.parameters.events.directives.PBTDMDtrackingDataTypesType();
        try (ByteArrayInputStream is = new ByteArrayInputStream(embedded.getData()))
        {
            set.decode(is);
        }
        catch (IOException e)
        {
            throw new UncheckedIOException("Cannot decode the tracking data types", e);
        }
        set.getTrackingDataType().forEach(t -> types.add(TrackingDataType.of(t.longValue())));
        return types;
    }

    /**
     * Only the provider transfers segments.
     *
     * @return {@link CstsResult#UNEXPECTED_OPERATION_TYPE}
     */
    @Override
    public CstsResult transferAtomicSegment(String atomicSegment, Time generationTime)
    {
        return CstsResult.UNEXPECTED_OPERATION_TYPE;
    }

    @Override
    protected CstsResult doInformOperationReturn(IConfirmedOperation confOperation)
    {
        if (confOperation.getType() == OperationType.START && confOperation.getResult() == OperationResult.POSITIVE)
        {
            try
            {
                this.tdmHeader = TdmHeaderExtension.decode(confOperation.getReturnExtension());
            }
            catch (IOException e)
            {
                // 4.5.2.1.3.2 requires the header; the data still comes, without it
                LOG.log(Level.WARNING, "Positive START return without a valid TDM header", e);
                this.tdmHeader = null;
            }
        }
        return super.doInformOperationReturn(confOperation);
    }
}

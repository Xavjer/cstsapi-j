package esa.egos.csts.tracking.data.procedures;

import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import esa.egos.csts.api.diagnostics.StartDiagnostic;
import esa.egos.csts.api.diagnostics.StartDiagnosticType;
import esa.egos.csts.api.enumerations.CstsResult;
import esa.egos.csts.api.enumerations.OperationResult;
import esa.egos.csts.api.enumerations.OperationType;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.operations.IConfirmedOperation;
import esa.egos.csts.api.operations.IOperation;
import esa.egos.csts.api.operations.IStart;
import esa.egos.csts.api.parameters.impl.IntegerArrayConfigurationParameter;
import esa.egos.csts.api.procedures.buffereddatadelivery.BufferedDataDeliveryProvider;
import esa.egos.csts.api.procedures.impl.ProcedureType;
import esa.egos.csts.api.types.Time;

/**
 * Provider side of the Buffered Tracking Data Message Delivery procedure
 * (CCSDS 922.2-B-2, section 4).
 * <p>
 * The application sets the TDM header (or a supplier of it, so that each START
 * gets a header with its own creation date) and the tracking data types before
 * the user starts the procedure. A START while no header is set is rejected
 * with 'unable to comply'; the positive return always carries a header
 * (4.5.2.1.3.2).
 */
public class BufferedTrackingDataMessageDeliveryProvider extends BufferedDataDeliveryProvider
    implements IBufferedTrackingDataMessageDelivery
{
    private static final Logger LOG = Logger.getLogger(BufferedTrackingDataMessageDeliveryProvider.class.getName());

    /** The procedure type */
    public static final ProcedureType buffTrkDataMsgDel = ProcedureType.of(OIDs.buffTrkDataMsgDel);

    private volatile Supplier<String> tdmHeaderSupplier;

    /** The header of the START being processed or of the last positive one */
    private volatile String tdmHeader;

    @Override
    public ProcedureType getType()
    {
        return buffTrkDataMsgDel;
    }

    @Override
    protected void initializeConfigurationParameters()
    {
        super.initializeConfigurationParameters();
        // readable, not dynamically modifiable (table 4-3)
        addConfigurationParameter(new IntegerArrayConfigurationParameter(OIDs.pBTDMDtrackingDataTypes, true, false, this));
    }

    /**
     * Sets the TDM header sent with every positive START return.
     *
     * @param header the TDM header (CCSDS 503.0, 3.2), printable ASCII in lines
     */
    public void setTdmHeader(String header)
    {
        TdmHeaderExtension.encode(header); // checks the characters now, not at the user's START
        this.tdmHeaderSupplier = () -> header;
    }

    /**
     * Sets a supplier asked for the TDM header at each START, for a header with
     * the creation date of that START.
     *
     * @param supplier gives the TDM header; null from it rejects the START
     */
    public void setTdmHeader(Supplier<String> supplier)
    {
        this.tdmHeaderSupplier = supplier;
    }

    @Override
    public String getTdmHeader()
    {
        return this.tdmHeader;
    }

    /**
     * Configures the tracking data types this procedure delivers, before the
     * service instance is bound.
     *
     * @param types one or more tracking data types (4.4.3.2)
     */
    public void setTrackingDataTypes(Set<TrackingDataType> types)
    {
        if (types.isEmpty())
        {
            throw new IllegalArgumentException("tracking-data-types needs one or more types (4.4.3.2)");
        }
        trackingDataTypesParameter().initializeValue(types.stream().mapToLong(TrackingDataType::getCode).sorted().toArray());
    }

    @Override
    public Set<TrackingDataType> getTrackingDataTypes()
    {
        Set<TrackingDataType> types = EnumSet.noneOf(TrackingDataType.class);
        long[] codes = trackingDataTypesParameter().getValue();
        if (codes != null)
        {
            for (long code : codes)
            {
                types.add(TrackingDataType.of(code));
            }
        }
        return types;
    }

    private IntegerArrayConfigurationParameter trackingDataTypesParameter()
    {
        return (IntegerArrayConfigurationParameter) getConfigurationParameter(OIDs.pBTDMDtrackingDataTypes);
    }

    @Override
    public CstsResult transferAtomicSegment(String atomicSegment, Time generationTime)
    {
        return transferData(atomicSegment.getBytes(StandardCharsets.US_ASCII), generationTime);
    }

    @Override
    protected CstsResult doInformOperationInvoke(IOperation operation)
    {
        if (operation.getType() == OperationType.START)
        {
            String header = currentHeader();
            if (header == null)
            {
                IStart start = (IStart) operation;
                start.setStartDiagnostic(new StartDiagnostic(StartDiagnosticType.UNABLE_TO_COMPLY,
                                                             "No TDM header configured"));
                return forwardReturnToProxy(start);
            }
            this.tdmHeader = header;
        }
        return super.doInformOperationInvoke(operation);
    }

    private String currentHeader()
    {
        Supplier<String> supplier = this.tdmHeaderSupplier;
        if (supplier == null)
        {
            return null;
        }
        try
        {
            String header = supplier.get();
            if (header != null)
            {
                TdmHeaderExtension.encode(header);
            }
            return header;
        }
        catch (RuntimeException e)
        {
            LOG.log(Level.WARNING, "The TDM header supplier failed, the START is rejected", e);
            return null;
        }
    }

    @Override
    public CstsResult forwardReturnToProxy(IConfirmedOperation confirmedOperation)
    {
        if (confirmedOperation.getType() == OperationType.START
            && confirmedOperation.getResult() == OperationResult.POSITIVE)
        {
            // 4.5.2.1.3.2: the TDM header in the return if and only if positive
            confirmedOperation.setReturnExtension(TdmHeaderExtension.encode(this.tdmHeader));
        }
        return super.forwardReturnToProxy(confirmedOperation);
    }
}

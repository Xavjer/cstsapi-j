package esa.egos.csts.forward.frame.procedures;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

import com.beanit.jasn1.ber.ReverseByteArrayOutputStream;
import com.beanit.jasn1.ber.types.BerNull;
import com.beanit.jasn1.ber.types.BerType;

import b2.ccsds.buffered.frame.data.processing.pdus.BuffFrameDataProcStartInvocExt;
import b2.ccsds.csts.common.types.AdditionalText;
import b2.ccsds.csts.common.types.Extended;
import b2.ccsds.csts.common.types.IntUnsigned;
import b2.ccsds.sequence.controlled.frame.data.processing.pdus.SequContrFrameDataProcProcDataDiagnosticExt;
import b2.ccsds.sequence.controlled.frame.data.processing.pdus.SequContrFrameDataProcStartInvocExt;
import esa.egos.csts.api.extensions.EmbeddedData;
import esa.egos.csts.api.extensions.Extension;
import esa.egos.csts.api.oids.OIDs;
import esa.egos.csts.api.util.impl.CSTSUtils;

/**
 * Encoding of the extensions of the Forward Frame procedures (922.3-B-1
 * annexes C and D). The service is defined on framework issue 2 only.
 */
final class ForwardFrameExtensions
{
    private ForwardFrameExtensions()
    {
    }

    /**
     * @param inputQueueSize the new input-queue-size, null for 'unchanged'
     * @return the SequContrFrameDataProcStartInvocExt of a START invocation
     */
    static Extension scfdpStart(Long inputQueueSize)
    {
        SequContrFrameDataProcStartInvocExt ext = new SequContrFrameDataProcStartInvocExt();
        SequContrFrameDataProcStartInvocExt.SequContrFrameInputQueueSize size =
            new SequContrFrameDataProcStartInvocExt.SequContrFrameInputQueueSize();
        if (inputQueueSize == null)
        {
            size.setUnchanged(new BerNull());
        }
        else
        {
            size.setModify(new IntUnsigned(inputQueueSize));
        }
        ext.setSequContrFrameInputQueueSize(size);
        ext.setSequContrFrameDataProcStartInvocExtExtension(Extension.notUsed().encode(new Extended()));
        return Extension.of(EmbeddedData.of(OIDs.sequContrFrameDataProcStartInvocExt, encode(ext)));
    }

    /**
     * @param extension the extension of a START invocation
     * @return the requested input-queue-size, null for 'unchanged' or none
     */
    static Long scfdpStartInputQueueSize(Extension extension) throws IOException
    {
        if (extension == null || !extension.isUsed()
            || !OIDs.sequContrFrameDataProcStartInvocExt.equals(extension.getEmbeddedData().getOid()))
        {
            return null;
        }
        SequContrFrameDataProcStartInvocExt ext = new SequContrFrameDataProcStartInvocExt();
        decode(extension.getEmbeddedData(), ext);
        IntUnsigned modify = ext.getSequContrFrameInputQueueSize().getModify();
        return modify == null ? null : modify.longValue();
    }

    /**
     * The three values of the BFDP START extension, each null for 'unchanged'.
     */
    static final class BfdpStart
    {
        final Long inputQueueSize;

        final Long maximumForwardBufferSize;

        final Long processingLatencyLimit;

        BfdpStart(Long inputQueueSize, Long maximumForwardBufferSize, Long processingLatencyLimit)
        {
            this.inputQueueSize = inputQueueSize;
            this.maximumForwardBufferSize = maximumForwardBufferSize;
            this.processingLatencyLimit = processingLatencyLimit;
        }
    }

    static Extension bfdpStart(BfdpStart values)
    {
        BuffFrameDataProcStartInvocExt ext = new BuffFrameDataProcStartInvocExt();
        BuffFrameDataProcStartInvocExt.BuffFrameInputQueueSize queue = new BuffFrameDataProcStartInvocExt.BuffFrameInputQueueSize();
        if (values.inputQueueSize == null)
        {
            queue.setUnchanged(new BerNull());
        }
        else
        {
            queue.setModify(new IntUnsigned(values.inputQueueSize));
        }
        BuffFrameDataProcStartInvocExt.BuffFrameMaximumForwardBufferSize buffer =
            new BuffFrameDataProcStartInvocExt.BuffFrameMaximumForwardBufferSize();
        if (values.maximumForwardBufferSize == null)
        {
            buffer.setUnchanged(new BerNull());
        }
        else
        {
            buffer.setModify(new IntUnsigned(values.maximumForwardBufferSize));
        }
        BuffFrameDataProcStartInvocExt.BuffFrameProcessingLatencyLimit latency =
            new BuffFrameDataProcStartInvocExt.BuffFrameProcessingLatencyLimit();
        if (values.processingLatencyLimit == null)
        {
            latency.setUnchanged(new BerNull());
        }
        else
        {
            latency.setModify(new IntUnsigned(values.processingLatencyLimit));
        }
        ext.setBuffFrameInputQueueSize(queue);
        ext.setBuffFrameMaximumForwardBufferSize(buffer);
        ext.setBuffFrameProcessingLatencyLimit(latency);
        ext.setBuffFrameDataProcStartInvocExtExtension(Extension.notUsed().encode(new Extended()));
        return Extension.of(EmbeddedData.of(OIDs.buffFrameDataProcStartInvocExt, encode(ext)));
    }

    static BfdpStart bfdpStart(Extension extension) throws IOException
    {
        if (extension == null || !extension.isUsed()
            || !OIDs.buffFrameDataProcStartInvocExt.equals(extension.getEmbeddedData().getOid()))
        {
            return new BfdpStart(null, null, null);
        }
        BuffFrameDataProcStartInvocExt ext = new BuffFrameDataProcStartInvocExt();
        decode(extension.getEmbeddedData(), ext);
        return new BfdpStart(value(ext.getBuffFrameInputQueueSize().getModify()),
                             value(ext.getBuffFrameMaximumForwardBufferSize().getModify()),
                             value(ext.getBuffFrameProcessingLatencyLimit().getModify()));
    }

    /**
     * @return the SequContrFrameDataProcProcDataDiagnosticExt of a negative
     *         PROCESS-DATA return
     */
    static EmbeddedData scfdpDiagnostic(FrameDiagnostic diagnostic, String text)
    {
        SequContrFrameDataProcProcDataDiagnosticExt ext = new SequContrFrameDataProcProcDataDiagnosticExt();
        AdditionalText additionalText = new AdditionalText(CSTSUtils.encodeString(text));
        switch (diagnostic)
        {
            case INVALID_GVCID:
                ext.setInvalidGvcid(additionalText);
                break;
            case FRAME_TOO_SHORT:
                ext.setFrameTooShort(additionalText);
                break;
            case FRAME_TOO_LONG:
                ext.setFrameTooLong(additionalText);
                break;
            default:
                throw new IllegalArgumentException(String.valueOf(diagnostic));
        }
        return EmbeddedData.of(OIDs.sequContrFrameDataProcProcDataDiagnosticExt, encode(ext));
    }

    /**
     * @return the frame diagnostic carried, null if the embedded data is not
     *         the SCFDP diagnostic extension
     */
    static FrameDiagnostic scfdpDiagnostic(EmbeddedData embedded) throws IOException
    {
        if (embedded == null || !OIDs.sequContrFrameDataProcProcDataDiagnosticExt.equals(embedded.getOid()))
        {
            return null;
        }
        SequContrFrameDataProcProcDataDiagnosticExt ext = new SequContrFrameDataProcProcDataDiagnosticExt();
        decode(embedded, ext);
        if (ext.getInvalidGvcid() != null)
        {
            return FrameDiagnostic.INVALID_GVCID;
        }
        if (ext.getFrameTooShort() != null)
        {
            return FrameDiagnostic.FRAME_TOO_SHORT;
        }
        if (ext.getFrameTooLong() != null)
        {
            return FrameDiagnostic.FRAME_TOO_LONG;
        }
        return null;
    }

    private static Long value(IntUnsigned modify)
    {
        return modify == null ? null : modify.longValue();
    }

    private static byte[] encode(BerType value)
    {
        try (ReverseByteArrayOutputStream os = new ReverseByteArrayOutputStream(64, true))
        {
            value.encode(os);
            return os.getArray();
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    private static void decode(EmbeddedData embedded, BerType value) throws IOException
    {
        try (ByteArrayInputStream is = new ByteArrayInputStream(embedded.getData()))
        {
            value.decode(is);
        }
    }
}

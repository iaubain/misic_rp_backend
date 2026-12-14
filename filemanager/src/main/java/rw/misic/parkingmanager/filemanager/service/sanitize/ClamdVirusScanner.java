package rw.misic.parkingmanager.filemanager.service.sanitize;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import rw.misic.parkingmanager.filemanager.config.FileManagerProperties;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * ClamAV {@code clamd} client over TCP, speaking the INSTREAM protocol:
 *
 * <pre>
 *   -> zINSTREAM\0
 *   -> &lt;4-byte BE length&gt;&lt;chunk bytes&gt; … 0-length terminator (4 zero bytes)
 *   &lt;- "stream: OK\0"  |  "stream: &lt;signature&gt; FOUND\0"  |  "&lt;code&gt;: ERROR\0"
 * </pre>
 *
 * Active only when {@code filemanager.scanner.enabled=true} — the Noop impl covers the rest
 * of the time without needing the bean in the context.
 */
@Component
@ConditionalOnProperty(value = "filemanager.scanner.enabled", havingValue = "true")
public class ClamdVirusScanner implements VirusScanner {

    private static final Logger log = LoggerFactory.getLogger(ClamdVirusScanner.class);
    private static final int CHUNK = 32 * 1024;

    private final FileManagerProperties props;

    public ClamdVirusScanner(FileManagerProperties props) {
        this.props = props;
        log.info("ClamdVirusScanner active against {}:{}",
                props.getScanner().getHost(), props.getScanner().getPort());
    }

    @Override
    public Verdict verdict() {
        return Verdict.ACTIVE;
    }

    @Override
    public ScanResult scan(Path path) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(props.getScanner().getHost(),
                            props.getScanner().getPort()),
                    props.getScanner().getConnectTimeoutMs());
            socket.setSoTimeout(props.getScanner().getReadTimeoutMs());

            OutputStream out = socket.getOutputStream();
            InputStream in = socket.getInputStream();
            out.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));

            try (InputStream file = Files.newInputStream(path)) {
                byte[] buf = new byte[CHUNK];
                int n;
                while ((n = file.read(buf)) > 0) {
                    ByteBuffer len = ByteBuffer.allocate(4).putInt(n);
                    out.write(len.array());
                    out.write(buf, 0, n);
                }
                out.write(new byte[]{0, 0, 0, 0});
                out.flush();
            }

            StringBuilder resp = new StringBuilder();
            int c;
            while ((c = in.read()) > 0) resp.append((char) c);
            String reply = resp.toString().trim();
            log.debug("clamd reply for {}: {}", path.getFileName(), reply);

            if (reply.endsWith("OK")) {
                return new ScanResult(ScanResult.Outcome.CLEAN, reply);
            }
            if (reply.contains("FOUND")) {
                return new ScanResult(ScanResult.Outcome.INFECTED, reply);
            }
            return new ScanResult(ScanResult.Outcome.FAILED, reply);
        } catch (IOException ex) {
            log.warn("clamd scan failed for {}: {}", path, ex.getMessage());
            return new ScanResult(ScanResult.Outcome.FAILED, ex.getMessage());
        }
    }
}

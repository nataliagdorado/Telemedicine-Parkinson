package server;

import common.SessionInfo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import server.data.FileSignalStore;
import server.data.Patient;
import server.data.RepositoryException;
import server.data.SqliteRepository;

import java.io.ByteArrayInputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class AdministratorShutdownTest {
    @TempDir
    Path tempDir;

    @Test
    void authenticatedAdminShutdownReleasesClientsAndStorage() throws Exception {
        String password = "test-admin-password";
        String salt = AdminAuth.generateSalt();
        String hash = AdminAuth.hashPassword(password, salt);
        ClientRegistry registry = new ClientRegistry();
        SqliteRepository repository = new SqliteRepository(tempDir.resolve("telemed.db"));
        FileSignalStore signalStore = new FileSignalStore(tempDir.resolve("signals"));
        ServerSocket listener = new ServerSocket(0);
        int listenerPort = listener.getLocalPort();
        Socket clientSocket = new Socket("127.0.0.1", listener.getLocalPort());
        Socket handlerSocket = listener.accept();
        Path recording;
        ClientHandler handler;
        Thread handlerThread;
        ShutdownCoordinator coordinator;

        try {
            Patient patient = new Patient("P001", "Synthetic patient", null, null, null);
            repository.savePatient(patient);
            SessionInfo session = new SessionInfo(
                    "SES-shutdown-test", patient.getPatientId(), LocalDateTime.now(), 100, new int[]{0, 1, 2, 3});
            recording = Path.of(signalStore.openRecording(session, patient));

            handler = new ClientHandler(handlerSocket, repository, signalStore, registry);
            handlerThread = new Thread(handler, "shutdown-test-client");
            handlerThread.start();
            assertTrue(waitForRegisteredClient(registry, 2, TimeUnit.SECONDS),
                    "Client handler did not register before shutdown");

            coordinator = new ShutdownCoordinator(listener, registry, signalStore, repository);
            AtomicBoolean exitRequested = new AtomicBoolean();
            AdminConsole console = new AdminConsole(
                    registry,
                    new SessionManager(),
                    coordinator,
                    hash,
                    salt,
                    () -> exitRequested.set(true));

            java.io.InputStream previousInput = System.in;
            try {
                System.setIn(new ByteArrayInputStream(
                        ("stop\n" + password + "\ny\n").getBytes(StandardCharsets.UTF_8)));
                console.run();
            } finally {
                System.setIn(previousInput);
            }

            assertTrue(exitRequested.get(), "Authenticated shutdown should invoke the process exit action");
            assertFalse(coordinator.isRunning());
            assertTrue(listener.isClosed(), "Shutdown should close the listening socket");
            try (ServerSocket rebound = new ServerSocket(listenerPort)) {
                assertTrue(rebound.isBound(), "Shutdown should release the listening port");
            }
            assertEquals(-1, clientSocket.getInputStream().read(), "Shutdown should disconnect active clients");
            assertTrue(handlerThreadFinished(handlerThread, 2, TimeUnit.SECONDS),
                    "Client handler should finish after its socket is closed");
            assertEquals(0, registry.getActiveClientCount(), "Disconnected handler should unregister itself");

            assertTrue(Files.readString(recording, StandardCharsets.UTF_8).contains("nSeq,t_s,EMG,ACC_X,ACC_Y,ACC_Z"),
                    "Shutdown should flush and close the active signal recording");
            Files.delete(recording);
            assertFalse(Files.exists(recording), "Closed signal file should be releasable after shutdown");
            assertThrows(RepositoryException.class, () -> repository.findPatient("P001"),
                    "Shutdown should close the repository connection");
        } finally {
            if (listener.isBound() && !listener.isClosed()) {
                if (registry.getActiveClientCount() > 0) {
                    for (ClientHandler client : registry.getConnectedClients()) {
                        client.closeSocket();
                    }
                }
                listener.close();
            }
            clientSocket.close();
            handlerSocket.close();
            signalStore.close();
            repository.close();
        }
    }

    private static boolean waitForRegisteredClient(ClientRegistry registry, long timeout, TimeUnit unit)
            throws InterruptedException {
        long deadline = System.nanoTime() + unit.toNanos(timeout);
        while (registry.getActiveClientCount() == 0 && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        return registry.getActiveClientCount() == 1;
    }

    private static boolean handlerThreadFinished(Thread thread, long timeout, TimeUnit unit)
            throws InterruptedException {
        thread.join(unit.toMillis(timeout));
        return !thread.isAlive();
    }
}

package server;

import common.SessionInfo;
import server.data.Patient;
import server.data.Repository;
import server.data.RepositoryException;

import java.awt.*;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.List;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.List;

public class ServerAdminFrame extends JFrame {

    private final int port;
    private final ClientRegistry clientRegistry;
    private final Repository repository;
    private final ShutdownCoordinator shutdownCoordinator;
    private final String adminHash;
    private final String adminSalt;

    private final DefaultTableModel connectedModel;
    private final DefaultTableModel sessionsModel;
    private final JLabel statusLabel;

    public ServerAdminFrame(int port,
                            ClientRegistry clientRegistry,
                            Repository repository,
                            ShutdownCoordinator shutdownCoordinator,
                            String adminHash,
                            String adminSalt) {
        this.port = port;
        this.clientRegistry = clientRegistry;
        this.repository = repository;
        this.shutdownCoordinator = shutdownCoordinator;
        this.adminHash = adminHash;
        this.adminSalt = adminSalt;

        setTitle("TremorLink · Hospital Server Admin Console (Port " + port + ")");
        setSize(880, 540);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);

        // Barra superior
        JPanel topBar = new JPanel(new BorderLayout());
        topBar.setBackground(new Color(24, 24, 27));
        topBar.setBorder(new EmptyBorder(10, 14, 10, 14));

        statusLabel = new JLabel("SERVER ONLINE · Listening on TCP :" + port);
        statusLabel.setForeground(new Color(74, 222, 128));
        statusLabel.setFont(new Font("Monospaced", Font.BOLD, 13));

        JButton shutdownBtn = new JButton("Safe Server Shutdown");
        shutdownBtn.setBackground(new Color(220, 38, 38));
        shutdownBtn.setForeground(Color.WHITE);
        shutdownBtn.setFocusPainted(false);
        shutdownBtn.addActionListener(e -> handleSafeShutdown());

        JButton addPatientBtn = new JButton("Add Patient");
        addPatientBtn.setBackground(new Color(37, 99, 235));
        addPatientBtn.setForeground(Color.WHITE);
        addPatientBtn.setFocusPainted(false);
        addPatientBtn.addActionListener(e -> handleAddPatient());

        JPanel buttonsPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttonsPanel.setOpaque(false);
        buttonsPanel.add(addPatientBtn);
        buttonsPanel.add(shutdownBtn);

        topBar.add(statusLabel, BorderLayout.WEST);
        topBar.add(buttonsPanel, BorderLayout.EAST);

        // Tabla 1: Sockets conectados actualmente
        connectedModel = new DefaultTableModel(new String[]{"#", "Remote Socket Address", "Connection State"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        JTable connectedTable = new JTable(connectedModel);
        JPanel connectedPanel = new JPanel(new BorderLayout());
        connectedPanel.setBorder(BorderFactory.createTitledBorder("Active Client Sockets (Live via ClientRegistry)"));
        connectedPanel.add(new JScrollPane(connectedTable), BorderLayout.CENTER);

        // Tabla 2: Historial de sesiones de monitorización
        sessionsModel = new DefaultTableModel(new String[]{"Session ID", "Patient ID", "Sampling Rate", "Start Time", "End Time", "Status"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        JTable sessionsTable = new JTable(sessionsModel);
        JPanel sessionsPanel = new JPanel(new BorderLayout());
        sessionsPanel.setBorder(BorderFactory.createTitledBorder("Recorded Monitoring Sessions (Repository)"));
        sessionsPanel.add(new JScrollPane(sessionsTable), BorderLayout.CENTER);

        JSplitPane splitPane = new JSplitPane(JSplitPane.VERTICAL_SPLIT, connectedPanel, sessionsPanel);
        splitPane.setDividerLocation(190);
        splitPane.setBorder(new EmptyBorder(10, 10, 10, 10));

        add(topBar, BorderLayout.NORTH);
        add(splitPane, BorderLayout.CENTER);

        // Refresco automático cada 2 segundos
        Timer refreshTimer = new Timer(2000, e -> refreshData());
        refreshTimer.start();
        refreshData();
    }

    private void refreshData() {
        // Clientes conectados en tiempo real
        connectedModel.setRowCount(0);
        if (clientRegistry != null) {
            int count = clientRegistry.getActiveClientCount();
            statusLabel.setText("● SERVER ONLINE (Port " + port + ") · Active Sockets: " + count);

            int idx = 1;
            for (ClientHandler client : clientRegistry.getConnectedClients()) {
                connectedModel.addRow(new Object[]{
                        idx++,
                        client.getRemoteAddress(),
                        "CONNECTED"
                });
            }
        }

        // Sesiones registradas en el Repository
        sessionsModel.setRowCount(0);
        if (repository != null) {
            try {
                List<Patient> patients = repository.findAllPatients();
                for (Patient p : patients) {
                    List<SessionInfo> sessions = repository.findSessions(p.getPatientId());
                    for (SessionInfo s : sessions) {
                        sessionsModel.addRow(new Object[]{
                                s.getSessionId(),
                                s.getPatientId(),
                                s.getSamplingRateHz() + " Hz",
                                s.getStartTime(),
                                s.getEndTime() != null ? s.getEndTime() : "In progress...",
                                s.getStatus()
                        });
                    }
                }
            } catch (Exception ignored) {
            }
        }
    }

    //Nuevo paciente desde la ventana de administración
    //Pide datos clinicos, contraseña y contraseña de admin
    //la contra del paciente se guarda como hash con salt
    //puede iniciar sesion cuando termina el alta sin reiniciar servidor

    private void handleAddPatient() {
        if (repository == null) {
            JOptionPane.showMessageDialog(this, "Repository not available", "Add Patient", JOptionPane.ERROR_MESSAGE);
            return;
        }

        JTextField idField = new JTextField(suggestNextPatientId());
        JTextField nameField = new JTextField();
        JTextField birthField = new JTextField();
        birthField.setToolTipText("yyyy-MM-dd, e.g. 1958-04-21");
        JTextField diagYearField = new JTextField();
        JTextField medsField = new JTextField();
        medsField.setToolTipText("e.g. Levodopa 8:00, 14:00, 20:00");
        JPasswordField pwdField = new JPasswordField();
        JPasswordField pwdConfirmField = new JPasswordField();
        JPasswordField adminPwdField = new JPasswordField();

        JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
        form.add(new JLabel("Patient ID:"));                     form.add(idField);
        form.add(new JLabel("Full name:"));                      form.add(nameField);
        form.add(new JLabel("Birth date (yyyy-MM-dd):"));        form.add(birthField);
        form.add(new JLabel("Diagnosis year:"));                 form.add(diagYearField);
        form.add(new JLabel("Medication schedule:"));            form.add(medsField);
        form.add(new JLabel("Initial password:"));               form.add(pwdField);
        form.add(new JLabel("Confirm password:"));               form.add(pwdConfirmField);
        form.add(new JSeparator());                              form.add(new JSeparator());
        form.add(new JLabel("Admin password:"));                 form.add(adminPwdField);

        while (true) {
            int option = JOptionPane.showConfirmDialog(
                    this, form, "Add Patient",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (option != JOptionPane.OK_OPTION) {
                return;
            }

            char[] pwd = pwdField.getPassword();
            char[] pwdConfirm = pwdConfirmField.getPassword();
            char[] adminPwd = adminPwdField.getPassword();
            try {
                // 1. Solo el administrador puede dar de alta pacientes
                if (!AdminAuth.verifyPassword(new String(adminPwd), adminHash, adminSalt)) {
                    showError("Invalid administrator password");
                    adminPwdField.setText("");
                    continue;
                }

                // 2. Validacion de los datos
                String id = idField.getText().trim().toUpperCase();
                String name = nameField.getText().trim();
                String meds = medsField.getText().trim();

                if (!id.matches("P\\d{3,}")) {
                    showError("Patient ID must look like P005 (P + at least 3 digits)");
                    continue;
                }
                if (name.isEmpty()) {
                    showError("Name is required");
                    continue;
                }

                LocalDate birthDate;
                try {
                    birthDate = LocalDate.parse(birthField.getText().trim());
                } catch (DateTimeParseException ex) {
                    showError("Birth date must use the format yyyy-MM-dd");
                    continue;
                }
                if (birthDate.isAfter(LocalDate.now())) {
                    showError("Birth date cannot be in the future");
                    continue;
                }

                Integer diagnosisYear = null;
                String diagText = diagYearField.getText().trim();
                if (!diagText.isEmpty()) {
                    try {
                        diagnosisYear = Integer.parseInt(diagText);
                    } catch (NumberFormatException ex) {
                        showError("Diagnosis year must be a number");
                        continue;
                    }
                    if (diagnosisYear < birthDate.getYear() || diagnosisYear > LocalDate.now().getYear()) {
                        showError("Diagnosis year must be between the birth year and the current year");
                        continue;
                    }
                }

                if (pwd.length < 4) {
                    showError("Initial password must have at least 4 characters");
                    continue;
                }
                if (!Arrays.equals(pwd, pwdConfirm)) {
                    showError("Passwords do not match");
                    continue;
                }

                // 3. Comprobar que el id no existe ya
                if (repository.findPatient(id).isPresent()) {
                    showError("A patient with ID " + id + " already exists");
                    continue;
                }

                // 4. Hash + salt y guardado en el almacenamiento activo (JSON o SQLite)
                String salt = AdminAuth.generateSalt();
                String hash = AdminAuth.hashPassword(new String(pwd), salt);
                Patient patient = new Patient(id, name, birthDate, diagnosisYear,
                        meds.isEmpty() ? null : meds, hash, salt);
                repository.savePatient(patient);

                JOptionPane.showMessageDialog(this,
                        "Patient " + id + " (" + name + ") registered.\nThey can log in now with the initial password.",
                        "Add Patient", JOptionPane.INFORMATION_MESSAGE);
                refreshData();
                return;

            } catch (RepositoryException ex) {
                showError("Could not save the patient: " + ex.getMessage());
                return;
            } finally {
                // No dejar contrasenas en memoria mas de lo necesario
                Arrays.fill(pwd, '\0');
                Arrays.fill(pwdConfirm, '\0');
                Arrays.fill(adminPwd, '\0');
            }
        }
    }

    /** Propone el siguiente id libre (P005, P006...) a partir de los pacientes existentes. */
    private String suggestNextPatientId() {
        int max = 0;
        try {
            for (Patient p : repository.findAllPatients()) {
                String pid = p.getPatientId();
                if (pid != null && pid.matches("P\\d+")) {
                    max = Math.max(max, Integer.parseInt(pid.substring(1)));
                }
            }
        } catch (RepositoryException ignored) {
        }
        return String.format("P%03d", max + 1);
    }

    private void showError(String msg) {
        JOptionPane.showMessageDialog(this, msg, "Add Patient", JOptionPane.ERROR_MESSAGE);
    }


    private void handleSafeShutdown() {
        int active = clientRegistry != null ? clientRegistry.getActiveClientCount() : 0;
        JPasswordField pwdField = new JPasswordField();
        Object[] message = {
                "Active connected clients: " + active,
                "Enter Admin Password to stop server cleanly:",
                pwdField
        };

        int option = JOptionPane.showConfirmDialog(
                this,
                message,
                "Safe Server Shutdown",
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.WARNING_MESSAGE
        );

        if (option == JOptionPane.OK_OPTION) {
            String entered = new String(pwdField.getPassword());
            if (AdminAuth.verifyPassword(entered, adminHash, adminSalt)) {
                int currentActive = clientRegistry != null ? clientRegistry.getActiveClientCount() : 0;
                if (currentActive > 0) {
                    int confirm = JOptionPane.showConfirmDialog(
                            this,
                            "There is " + currentActive + " client connected. Do you want to shut down the server?",
                            "Accept desconexion?",
                            JOptionPane.YES_NO_OPTION,
                            JOptionPane.WARNING_MESSAGE
                    );
                    if (confirm != JOptionPane.YES_OPTION) {
                        return;
                    }
                }

                dispose();
                if (shutdownCoordinator != null) {
                    shutdownCoordinator.stopServer();
                }
                System.exit(0);
            } else {
                JOptionPane.showMessageDialog(
                        this,
                        "Invalid administrator password",
                        "Authentication Failed",
                        JOptionPane.ERROR_MESSAGE
                );
            }
        }
    }
}
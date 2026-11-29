package server.data;

import server.AdminAuth;

import java.time.LocalDate;
import java.util.List;

/**
 * Pacientes iniciales (ficticios) que el hospital tiene dados de alta.
 * El servidor los carga al arrancar: sin ellos no se podría guardar ningún reporte,
 * porque el proyecto no tiene pantalla de registro de pacientes.
 */
public final class SeedData {

    private SeedData() {}   // solo métodos estáticos: no se instancia

    private static Patient createWithPassword(String id, String name, LocalDate birth, int diagYear, String meds, String rawPassword) {
        String salt = AdminAuth.generateSalt();
        String hash = AdminAuth.hashPassword(rawPassword, salt);
        return new Patient(id, name, birth, diagYear, meds, hash, salt);
    }
    /** Lista nueva en cada llamada: Patient es mutable y no conviene compartir instancias. */
    static List<Patient> demoPatients() {
        return List.of(
                createWithPassword("P001", "Sarah Deb",  LocalDate.of(1955, 3, 12),  2018, "Levodopa 8:00, 14:00, 20:00", "1234"),
                createWithPassword("P002", "Diego Dotti",    LocalDate.of(1961, 7, 2),   2021, "Levodopa 9:00, 21:00", "1234"),
                createWithPassword("P003", "Natalia Garcia", LocalDate.of(1948, 11, 25), 2012, "Levodopa 8:00, 12:00, 16:00, 20:00; Rasagilina 8:00", "1234"),
                createWithPassword("P004", "Alberto Gil", LocalDate.of(1970, 1, 30),  2024, "Pramipexol 9:00, 21:00", "1234")
        );
    }
    /**
     * Da de alta los pacientes de prueba que todavía no existan.
     * Idempotente: se puede llamar en cada arranque sin duplicar nada.
     *
     * @return cuántos pacientes se han añadido (0 si ya estaban todos)
     */
    public static int loadIfMissing(Repository repo) throws RepositoryException {
        if (repo == null) {
            throw new RepositoryException("Falta el repositorio");
        }
        int added = 0;
        for (Patient p : demoPatients()) {
            if (repo.findPatient(p.getPatientId()).isEmpty()) {
                repo.savePatient(p);
                added++;
            }
        }
        return added;
    }
}
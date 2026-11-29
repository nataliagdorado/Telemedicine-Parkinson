//POJO COMPARTIDO --> SE TRANSMITE POR LA RED TCP/IP ENTRE CLIENTE PACIENTE Y EL SERVIDOR
//Implementan Serializable para ser convertidos a JSON sin problemas

//Agrupa y empaqueta las lecturas dek BITalino
//requisito R3

package common;

import java.io.Serializable;
import java.util.List;
// Empaqueto en un único bloque los cuatro canales del bitalino con session ID
// Esta conectado con session info por foreign key. SampleBlock envia el sessionID para que Command router sepa a qué sesion abierta
// pertenece el pquete
public class SampleBlock implements Serializable {
    private static final long serialVersionUID = 2L;

    private String sessionId;
    private List<Integer> emgSamples;
    private List<Integer> accSamples;

    public SampleBlock() {}

    public SampleBlock(String sessionId, List<Integer> emgSamples, List<Integer> accSamples) {
        this.sessionId = sessionId;
        this.emgSamples = emgSamples;
        this.accSamples = accSamples;
    }

    public String getSessionId() {
        return sessionId;
    }

    public List<Integer> getEmgSamples() {
        return emgSamples;
    }

    public List<Integer> getAccSamples() {
        return accSamples;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public void setEmgSamples(List<Integer> emgSamples) {
        this.emgSamples = emgSamples;
    }

    public void setAccSamples(List<Integer> accSamples) {
        this.accSamples = accSamples;
    }

    @Override
    public String toString() {
        return "SampleBlock{" +
                "sessionId='" + sessionId + '\'' +
                ", emgSamples=" + emgSamples +
                ", accSamples=" + accSamples +
                '}';
    }
}
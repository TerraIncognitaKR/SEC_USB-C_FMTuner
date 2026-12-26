package com.terraincognitakr.sec.usbc.fmtuner;

import java.io.IOException;
import java.util.Locale;

/** Read-only FM IC access. Test mode is scoped to a single transaction. */
final class TunerDiagnostics {
    interface Delay {void sleep(long ms);}
    interface Operation<T> {T read() throws IOException;}
    private final Protocol protocol;
    private final Delay delay;
    private boolean needsDisable;
    TunerDiagnostics(Protocol protocol,Delay delay){this.protocol=protocol;this.delay=delay;}
    boolean needsDisable(){return needsDisable;}
    void cleanup() throws IOException {
        if(needsDisable){protocol.testMode(false);needsDisable=false;delay.sleep(20);}
    }
    <T> T read(Operation<T> operation) throws IOException {
        cleanup();
        needsDisable=true; // Even a timeout may have reached the device.
        IOException failure=null;
        try {
            try{protocol.testMode(true);}
            catch(Protocol.TestModeRejected e){needsDisable=false;throw e;}
            delay.sleep(20);
            return operation.read();
        }catch(IOException e){failure=e;throw e;}
        finally{
            try{cleanup();}
            catch(IOException e){if(failure!=null)failure.addSuppressed(e);else throw e;}
        }
    }
    static int rssi(byte[] register){return Protocol.le16(register,0)&0xff;}
    static String format(int address,byte[] bytes){
        return String.format(Locale.US,"0x%02X: %s (LE 0x%04X)",address,Protocol.hex(bytes),Protocol.le16(bytes,0));
    }
}

// Stop And Wait ARQ Protocol

import com.google.common.primitives.UnsignedInteger;

import java.io.DataOutput;
import java.net.DatagramPacket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.logging.Level;
import java.util.logging.Logger;

import static java.lang.Thread.sleep;

public class SW extends ARQAbst{
    Logger logger;
    long RTTStartTime = 0;
    long RTTEndTime = 0;
    double sRTT = receiveTimeout;
    double eRTT = 0;
    double devRTT = 0;
    boolean PacketLoss = true;
    double timeout = 0;

    public SW(Socket socket, int sessionID) {
        super(socket, sessionID); // call constructor of parent (ARQAbst)
        logger = Logger.getLogger(Logger.GLOBAL_LOGGER_NAME);
    }

    public SW(Socket socket) {
        super(socket); // call constructor of parent (ARQAbst)
        logger = Logger.getLogger(Logger.GLOBAL_LOGGER_NAME);
    }

    // ============== CLIENT
    // Send data and wait for acknowledge
    @Override
    public boolean data_req(byte[] hlData, int hlSize, boolean lastTransmission) {
        logger = Logger.getLogger(Logger.GLOBAL_LOGGER_NAME);
        byte[] data = generateDataPacket(hlData, hlSize); // add protocol header -> pNr, sessionID

        // try to send data paket again until ACK received
        retryCounterStat = 0;

        while (true){
            calcTimeout();

            RTTStartTime = System.currentTimeMillis();

            if (!PacketLoss && eRTT != 0) { // only apply eRTT if not 0, and not PacketLoss
                socket.setTimeout((int) timeout);
            }
            if (PacketLoss){ // use receiveTimeout on PacketLoss, cant calc real RTT
                socket.setTimeout(receiveTimeout);
            }

            socket.sendPacket(data);

            if (waitForAck(pNr)){
                PacketLoss = false;
                RTTEndTime = System.currentTimeMillis();

                logger.log(Level.FINE, "Client-SW: Data send");
                StartPacketSent = true;

                pNr = (pNr + 1) % pNumbers; // increase packet num (wrap around at 255)
                return true;
            }
            else{
                PacketLoss = true;
                RTTEndTime = System.currentTimeMillis();

                if (retryCounter == retryCounterStat) { // Stop if we reached max attempts of retransmission
                    return false;
                }
            }
        }
    }

    private void calcTimeout() {
        // calc sampleRTT
        sRTT = RTTEndTime - RTTStartTime;

        // calc estimatedRTT
        double alpha = 0.05;
        eRTT = (1 - alpha) * eRTT + alpha * sRTT;

        // calc devianceRTT
        double beta = 0.25;
        devRTT = (1 - beta) * devRTT + beta * Math.abs(sRTT - eRTT);

        // calc final RTO
        double calculatedTimeout = eRTT + 4 * devRTT;

        // limit timeout
        timeout = Math.max((double) receiveTimeout / 4, Math.min(receiveTimeout, calculatedTimeout));
    }

    @Override
    protected boolean waitForAck(int packetNr) {
        DatagramPacket ackPacket;

        // receive one ACK packet
        try {
            retryCounterStat++;
            retransmissionCounter++;

            ackPacket = socket.receivePacket();
        } catch (TimeoutException e) {
            logger.log(Level.FINE, "Client-SW: waitForAck: " + e);
            return false;
        }

        logger.log(Level.FINE, "Client-SW: Retries: " + retryCounterStat);
        retryCounterStat = 0;

        byte[] ackData = ackPacket.getData();
        // check if ACK is valid
        ByteBuffer ackPacketData = ByteBuffer.wrap(ackData);

        short ackSessionID = ackPacketData.getShort();
        int ackSessionIDInt = (int) ackSessionID & 0xFFFF;

        UnsignedInteger ackPacketNum = UnsignedInteger.valueOf(ackPacketData.get() & 0xFF); // 8 Bit
        int ackPacketNumInt = ackPacketNum.intValue();

        byte gbn = ackPacketData.get(ackPacketData.position());

        long CRC32Long = ackPacketData.getLong();
        int CRC32Int = (int) (CRC32Long >>> 24);

        if (CRC32Int != 0) {
            logger.log(Level.FINE, "Client-SW: waitForAck: CRC32 found!");
            backData = CRC32Int;
        }

        logger.log(Level.FINE, "Client-SW: waitForAck: SessionID: " + ackSessionIDInt + " PacketNr: " + ackPacketNumInt + " CRC32: " + Integer.toHexString(backData).toUpperCase());

        // ACK valid
        return ackSessionIDInt == sessionID && ackPacketNumInt == pNr;
    }

    @Override
    protected int getPacketNr(DatagramPacket packet) {
        byte[] data = packet.getData();
        // 3. Byte is packet-number
        logger.log(Level.FINE, "Client-SW: PacketNr: " + (data[2] & 0xFF));
        return data[2] & 0xFF;
    }

    @Override
    protected void getAckData(DatagramPacket packet) { // unused, function is in waitforAck

    }

    @Override
    protected int getSessionID(DatagramPacket packet) {
        byte[] data = packet.getData();
        ByteBuffer dataBuffer = ByteBuffer.wrap(data);

        short sessionID = dataBuffer.getShort(); //2 Bytes
        int sessionIDInt = (int) sessionID & 0xFFFF;

        logger.log(Level.FINE, "Client-SW: SessionID: " + sessionIDInt);
        return sessionIDInt;
    }

    @Override
    protected byte[] generateDataPacket(byte[] sendData, int dataSize) {
        // add PacketNr and SessionID to packet
        int sessionIDInt;
        if (pNr == 0 && !StartPacketSent) { // generate new SessionID for start packet
            Random random = new Random();
            sessionIDInt = random.nextInt() & 0xFFFF; // use only first 2 Bytes
            logger.log(Level.FINE, "Client-SW: SessionID: " + sessionIDInt);
            sessionID = sessionIDInt; // set global var for later use
        }
        else {
            sessionIDInt = sessionID;
            logger.log(Level.FINE, "Client-SW: SessionID: " + sessionIDInt);
        }

        UnsignedInteger packetNum = UnsignedInteger.valueOf(pNr); // 8 Bit
        byte packetNumByte = (byte) (packetNum.intValue() & 0xFF);
        logger.log(Level.FINE, "Client-SW: PacketNum: " + packetNum);

        ByteBuffer protocolHeaderData = ByteBuffer.allocate(2 + 1 + dataSize);
        protocolHeaderData.putShort((short) sessionIDInt);
        protocolHeaderData.put(packetNumByte);
        protocolHeaderData.put(sendData);

        return protocolHeaderData.array();
    }

    // ============= SERVER
    @Override
    public byte[] data_ind_req(int... values) throws TimeoutException, InterruptedException {
        DatagramPacket dataPacket;
        dataPacket = socket.receivePacket();
        RTTEndTime = System.currentTimeMillis();

        calcTimeout();
        //System.out.println("TO: " + timeout);



        if (values != null && values.length == 1) { // found data to send back to client via ACK paket
            ByteBuffer vals = ByteBuffer.allocate(4);
            vals.putInt(values[0]);
            vals.position(0);
            backData = vals.getInt();
            logger.log(Level.FINE, "Server-FT: BACKDATA: " + Integer.toHexString(getBackData()).toUpperCase());
            lastPacket = true;
        }

        // Read packet & strip out SW Header
        byte[] buffer = dataPacket.getData();
        ByteBuffer dataBuffer = ByteBuffer.wrap(buffer);

        short RecvSessionID = dataBuffer.getShort(); //2 Bytes
        int sessionIDInt = (int) RecvSessionID & 0xFFFF;
        logger.log(Level.FINE, "Server-SW: Recv Session-ID: " + sessionIDInt);

        int RecvPNr = UnsignedInteger.valueOf(dataBuffer.get() & 0xFF).intValue(); // 8 Bit
        logger.log(Level.FINE, "Server-SW: Recv PacketNum: " + RecvPNr);

        // read rest of data
        int remainingBytes = dataBuffer.remaining();
        byte[] data = new byte[remainingBytes];
        dataBuffer.get(data);

        // check for start if startpaket
        if (pNr == 0 && !StartPacketReceived) {
            // set SessionID only once at start
            sessionID = RecvSessionID;
            logger.log(Level.FINE, "Server-SW: Session-ID set as: " + sessionIDInt);

            boolean result = checkStart(dataPacket);
            if (result) {
                logger.log(Level.FINE, "Server-SW: Start received");
                StartPacketReceived = true;
            }
            if (!result) {
                logger.log(Level.FINE, "Server-SW: Invalid Start received");
                if (expiredSessionID == sessionID) {
                    logger.log(Level.FINE, "Server-SW: Expired SessionID: " + expiredSessionID);
                }
                resetState();
                return null;
            }
        }

        // check if sessionID/PNr is valid
        if (RecvSessionID == sessionID && RecvPNr == pNr){
            logger.log(Level.FINE, "Server-SW: Recv SessionID & PacketNum valid!");
            logger.log(Level.FINE, "Server-SW: Data received");
            RTTStartTime = System.currentTimeMillis();
            // last paket with CRC32
            if (lastPacket) {
                sendAck(pNr);
                closeConnection();
                return data;
            }

            sendAck(pNr);
            lastPNr = pNr; // remember last packet num

            pNr = (pNr + 1) % 256;
        }
        // check if sessionID/PNr is valid for repeated paket
        else if (RecvSessionID == sessionID && RecvPNr == lastPNr){
            logger.log(Level.FINE, "Server-SW: Repeated Paket Recv SessionID & PacketNum valid!");
            sendAck(lastPNr); // send ACK again
            //pNr = (pNr + 1) % 256;
            return "!*=DuPlIcAtE=*!".getBytes(); // make String as weird as possible otherwise correct data could be interpreted as duplicate...
        } else{
            logger.log(Level.FINE, "Server-SW: Recv SessionID / PacketNum invalid!");
            resetState();
            return null;
        }
        RTTStartTime = System.currentTimeMillis();
        return data;
    }

    @Override
    byte[] generateAckPacket(int packNr) {
        int sessionIDInt = sessionID; // 2 Byte
        UnsignedInteger packetNum = UnsignedInteger.valueOf(packNr); // 8 Bit/ 1Byte
        byte packetNumByte = (byte) (packetNum.intValue() & 0xFF);
        int gbn = 0; // 1 Byte

        UnsignedInteger CRC32 = UnsignedInteger.fromIntBits(backData); // 4 Byte -> when value is given in data_ind_req, it is set to backData aka CRC32

        ByteBuffer ackPacketData = ByteBuffer.allocate(2+1+1+4);
        ackPacketData.putShort((short) sessionIDInt);
        ackPacketData.put(packetNumByte);
        ackPacketData.put((byte) gbn);
        ackPacketData.putInt(backData);

        return ackPacketData.array();
    }

    @Override
    void sendAck(int packetNr) {
        socket.sendPacket(generateAckPacket(packetNr));
    }

    @Override
    boolean checkStart(DatagramPacket packet) {
        byte[] data = packet.getData();

        byte[] buffer = new byte[5];
        int buffpos = 0;
        for (int i=3; i<=7; i++){ // get Byte 3-7 where "Hello" is
            buffer[buffpos] = data[i];
            buffpos++;
        }

        String bufferAsString = new String(buffer, StandardCharsets.UTF_8);

        return bufferAsString.equals("Start");
    }

    @Override
    public void closeConnection() throws InterruptedException {
        // on last packet wait for repeated packet from client and send the ACK again
        socket.setTimeout((int) timeout); // use RTO-Timeout

            DatagramPacket dataPacket = null;
            try {
                dataPacket = socket.receivePacket();
            } catch (TimeoutException e) {

            }

            for (int j = 0; j < 10; j++) {
                // send ACK a bit more to prevent packet loss
                sendAck(pNr);
            }
            socket.setTimeout(0);
        }


}

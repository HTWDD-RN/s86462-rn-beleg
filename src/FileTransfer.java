import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;
import java.util.Timer;
import java.util.TimerTask;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.CheckedOutputStream;
import java.util.zip.Checksum;
import com.google.common.primitives.UnsignedInteger;
import com.google.common.primitives.UnsignedLong;

import static com.google.common.io.Files.getFileExtension;
import static com.google.common.io.Files.getNameWithoutExtension;

public class FileTransfer implements FT {
    private final ARQ myARQ;
    private String fileName;
    private String host;
    private final Socket socket;
    private String arq;
    private String dir;

    // for server pakets
    long curfileLen = 0; // count how many bytes we got so far compared to file size
    long remainingBytes = -1; // Difference between send and fileSize

    // create dataRateTimer for data rate
    Timer dataRateTimer = new Timer();
    TimerTask task = getTimerTask();

    boolean dataRateTimerPause = true;
    double avgDataRate = 0;
    double dataRateSum = 0;
    int dataRateSamples = 0;
    String UnitStringBit = "";

    UnsignedLong fileLen = null;
    long prevfileLen = 0;

    Logger logger;

    // Client constructor
    public FileTransfer(String host, Socket socket, String fileName, String arq) {
        this.host = host;  // Speichern der Parameter in Instanzvariablen
        this.socket = socket;
        this.fileName = fileName;
        this.arq = arq;

        myARQ = new SW(socket);
        logger = Logger.getLogger(Logger.GLOBAL_LOGGER_NAME);
        logger.log(Level.CONFIG, "FileTransfer: " + "ARQ: " + arq + " FileName: " + fileName + " Host: " + host);
        dataRateTimer.scheduleAtFixedRate(task, 0, 1000);
    }

    // Server constructor
    public FileTransfer(Socket socket, String dir) {
          // Speichern der Parameter in Instanzvariablen
        this.socket = socket;
        this.dir = dir;

        myARQ = new SW(socket);
        logger = Logger.getLogger(Logger.GLOBAL_LOGGER_NAME);
        logger.log(Level.CONFIG, "Server-FT: " + dir);
        dataRateTimer.scheduleAtFixedRate(task, 0, 1000);
    }

    // ================= CLIENT ======================

    public byte[] generateStartPacket() {
        File curFile = new File(fileName);

        // Create Start packet
        String Start = new String("Start".getBytes(), StandardCharsets.US_ASCII); // 5 Byte
        logger.log(Level.FINE, "Client-FT: StartStr: " + Start);
        fileLen = UnsignedLong.valueOf(curFile.length()); // 64 bit, 8 Byte
        logger.log(Level.FINE, "Client-FT: FileLen: " + fileLen);
        UnsignedInteger fileNameLen = UnsignedInteger.valueOf(curFile.getName().length()); // 16 bit, 2 Byte
        logger.log(Level.FINE, "Client-FT: FileNameLen: " + fileNameLen);
        String fileName = new String(curFile.getName().getBytes(), StandardCharsets.UTF_8); // variabel 1-255 Bit
        logger.log(Level.FINE, "Client-FT: FileNameStr: " + fileName);

        // calc CRC32
        ByteBuffer CRCData = ByteBuffer.allocate( 5 + 8 + 2 + fileNameLen.intValue()); // Data for CRC32 calc
        CRCData.order(ByteOrder.BIG_ENDIAN); // Byteorder
        CRCData.put(Start.getBytes());
        CRCData.putLong(fileLen.longValue());
        CRCData.putShort(fileNameLen.shortValue());
        CRCData.put(fileName.getBytes());

        CRC32 crc = new CRC32();
        crc.update(CRCData.array());
        UnsignedInteger CRC32Val = UnsignedInteger.valueOf(crc.getValue()); // 4 Byte
        logger.log(Level.FINE, "Client-FT: CRC32: " + Integer.toHexString(CRC32Val.intValue()).toUpperCase());

        // fill ByteBuffer with all elements
        ByteBuffer startPacketData = ByteBuffer.allocate(  5 + 8 + 2 + fileNameLen.intValue() + 4);
        startPacketData.put(Start.getBytes());
        startPacketData.putLong(fileLen.longValue());
        startPacketData.putShort(fileNameLen.shortValue());
        startPacketData.put(fileName.getBytes());
        startPacketData.putInt(CRC32Val.intValue());

        return startPacketData.array();
    }

    @Override
    public boolean file_req() {
        resetDataRateDisplay();
        logger = Logger.getLogger(Logger.GLOBAL_LOGGER_NAME);

        // Check if files exists
        File file = new File(fileName);
        if (!file.exists()){
            System.out.println("File " + fileName + " doesn't exist!");
            return false;
        }

        byte[] startPacketData = generateStartPacket();

        boolean ret = myARQ.data_req(startPacketData, startPacketData.length, true); // send start msg over ARQ
        if (!ret){
            System.out.println("Client-AW: File could not be sent. Reached max. number of retries for ACK.");
            return false;
        }

        logger.log(Level.FINE, "Client-FT: Start packet send");
        return true;
    }

    public boolean file_send(String fileName) throws IOException {
        // Öffnen der Datei
        File file = new File(fileName);
        FileInputStream fis = new FileInputStream(file);

        CRC32 CRC32Client = new CRC32();
        CheckedInputStream cis = new CheckedInputStream(fis, CRC32Client); // calc Checksum while reading

        // read only MTU sized chunks and send directly after that
        byte[] buffer;
        UnsignedInteger crc32Unsigned;

        while (true) {
            logger.log(Level.FINE, "-------------------------------------------");

            dataRateTimerPause = false;
            if (fileLen.longValue() < (long)myARQ.getMTU()){ // prelastpaket where file smaller than MTU
                curfileLen = curfileLen + fileLen.longValue();
            } else if (curfileLen > (fileLen.longValue() - myARQ.getMTU())) { // prelastpaket where file bigger than MTU
                curfileLen = curfileLen + (fileLen.longValue() - curfileLen);
            } else { // full MTU-paket
                curfileLen = curfileLen + myARQ.getMTU();
            }

            buffer = cis.readNBytes(myARQ.getMTU());

            if (buffer.length == 0) { // set lastTransmission to true at EOF
                resetDataRateDisplay();
                Checksum CRC32Val = cis.getChecksum();
                long CRC32ValInt = CRC32Val.getValue();
                crc32Unsigned = UnsignedInteger.valueOf(CRC32ValInt); // convert to unsigned int

                logger.log(Level.FINE, "Client-FT: CRC32: " + Integer.toHexString(crc32Unsigned.intValue()).toUpperCase());

                // only send CRC32 Value over the file as last paket
                ByteBuffer lastPacket = ByteBuffer.allocate(4);
                lastPacket.putInt(crc32Unsigned.intValue());

                boolean ret = myARQ.data_req(lastPacket.array(), lastPacket.capacity(), true);
                if (!ret){
                    resetDataRateDisplay();
                    System.out.println("Client-AW: File could not be sent. Reached max. number of retries for ACK.");
                    return false; // Packet retry 10 times and timeout
                }

                if (myARQ.getBackData() == crc32Unsigned.intValue()) {
                    logger.log(Level.FINE, "Client-FT: Server responded with same CRC32: " + Integer.toHexString(crc32Unsigned.intValue()).toUpperCase());
                }

                break;
            }

            String asciiBuffer = new String(buffer);

            logger.log(Level.FINE, "Client-FT: Read: " + asciiBuffer);
            boolean ret = myARQ.data_req(buffer, buffer.length, false);
            if (!ret){
                resetDataRateDisplay();
                System.out.println("Client-AW: File could not be sent. Reached max. number of retries for ACK.");
                return false; // Packet retry 10 times and timeout
            }

        }

        if (myARQ.getBackData() == crc32Unsigned.intValue()){
            logger.log(Level.FINE, "Client-FT: FINAL Checksum match!");
            logger.log(Level.FINE, "Client-FT: Total retries: " + myARQ.getRetransmissionCounter());
            return true;
        }
        else {
            logger.log(Level.FINE, "Client-FT: FINAL Checksum mismatch!");
            return false;
        }

    }
    // =================== SERVER =========================
    @Override
    public boolean file_init() throws IOException {
        // Receive start packet
        boolean isDuplicate = false;
        byte[] data;
        try {
            data = myARQ.data_ind_req(); // receiving data over ARQ
            if (data == null || data.length == 0) {
                logger.log(Level.SEVERE, "Server-FT: Start packet validation failed");
                myARQ.resetState();
                return false;  // don't start file transfer
            } else if (Arrays.equals(data, "!*=DuPlIcAtE=*!".getBytes())) { // dont handle repeated packet
                isDuplicate = true;
            }
        } catch (TimeoutException | InterruptedException e) {
            throw new RuntimeException(e);
        }

        ByteBuffer dataBuffer = null;
        String Start = null;
        //UnsignedLong fileLen = UnsignedLong.valueOf(0);
        UnsignedInteger fileNameLen;
        String fileName;
        UnsignedInteger CRC32Unsigned;
        UnsignedInteger CRC32Val;

        FileOutputStream recvFileOFS = null;
        CheckedOutputStream cos = null;

        // only run if no duplicate
        if (!isDuplicate) {

            // extract all the juicy data from Start packet
            dataBuffer = ByteBuffer.wrap(data);

            byte[] bufferStart = new byte[5];
            dataBuffer.get(bufferStart, 0, 5); // 5 Byte
            Start = new String(bufferStart, StandardCharsets.US_ASCII);
            logger.log(Level.FINE, "Server-FT: Recv StartStr: " + Start);

            fileLen = UnsignedLong.valueOf(dataBuffer.getLong()); // 64 bit, 8 Byte
            logger.log(Level.FINE, "Server-FT: Recv FileLen: " + fileLen);

            fileNameLen = UnsignedInteger.valueOf(dataBuffer.getShort()); // 16 bit, 2 Byte

            logger.log(Level.FINE, "Server-FT: Recv FileNameLen: " + fileNameLen);

            byte[] bufferFileName = new byte[fileNameLen.intValue()];
            dataBuffer.get(bufferFileName, 0, fileNameLen.intValue()); // variable 1-255Bit
            fileName = new String(bufferFileName, StandardCharsets.UTF_8);
            logger.log(Level.FINE, "Server-FT: Recv FileNameStr: " + fileName);

            // read CRC32 from dataBuffer and calculate it + compare it -> if mismatch then return false
            int CRC32 = dataBuffer.getInt();
            CRC32Unsigned = UnsignedInteger.fromIntBits(CRC32);
            logger.log(Level.FINE, "Server-FT: Recv CRC32: " + Long.toHexString(CRC32Unsigned.intValue()).toUpperCase());

            // calc CRC32 + compare!
            ByteBuffer CRCData = ByteBuffer.allocate(5 + 8 + 2 + fileNameLen.intValue()); // Data for CRC32 calc
            CRCData.put(Start.getBytes());
            CRCData.putLong(fileLen.longValue());
            CRCData.putShort(fileNameLen.shortValue());
            CRCData.put(fileName.getBytes());

            CRC32 crc = new CRC32();
            crc.update(CRCData.array());
            CRC32Val = UnsignedInteger.valueOf(crc.getValue()); // 4 Byte
            logger.log(Level.FINE, "Server-FT: Calc CRC32: " + Long.toHexString(CRC32Val.intValue()).toUpperCase());
            //int CRC32ValInt = CRC32Val.intValue();

            if (CRC32 == CRC32Val.intValue()) {
                logger.log(Level.FINE, "Server-FT: CRC32 match!");
            } else {
                logger.log(Level.FINE, "Server-FT: CRC32 mismatch!");
                myARQ.resetState();
                return false; // don't start file transfer
            }

            // create file to write received data into
            String fileExtension = getFileExtension(fileName);
            String fileNameNoExt = getNameWithoutExtension(fileName);

            // Create new file name
            int num = 0;
            String testFileName;
            while (true) {
                if (num == 0) { // first time check if files exists without number
                    testFileName = fileName;
                } else { // add a number until it finds one that isn't taken yet
                    testFileName = fileNameNoExt + num + "." + fileExtension;
                }

                File testFile = new File(testFileName);
                //System.out.println("Testfilename: " + testFileName);
                boolean testFileExists = testFile.exists();
                if (!testFileExists) {
                    break;
                }
                num++;
            }

            // Create new file
            File recvFile = new File(testFileName);
            logger.log(Level.FINE, "Server-FT: FileName: " + testFileName);
            boolean succ = recvFile.createNewFile();

            if (succ) {
                logger.log(Level.FINE, "Server-FT: File created!");
            } else {
                logger.log(Level.FINE, "Server-FT: File could not be created!");
                myARQ.resetState();
                return false;
            }

            // read data and write to file and COS for checksum calc
            recvFileOFS = new FileOutputStream(recvFile, true); // append: true
            CRC32 CRC32Server = new CRC32();
            cos = new CheckedOutputStream(recvFileOFS, CRC32Server);

            curfileLen = 0; // count how many bytes we got so far compared to file size
            remainingBytes = fileLen.longValue(); // Difference between send and fileSize

        }

        // receive file chunk packets
        byte[] fileChunkData;

        // start the DataRateTimer
        dataRateTimerPause = false;

        while(true) {
            logger.log(Level.FINE, "-------------------------------------------");
            byte[] fileChunkDataNoHeader;

            try {
                if (remainingBytes == 0){ // handle last packet -> send ACK + checksum back
                    assert cos != null;
                    return handleLastPaket(recvFileOFS, cos);
                }

                fileChunkData = myARQ.data_ind_req(); // otherwise read data packets normally
                if (fileChunkData == null || fileChunkData.length == 0) {
		            resetDataRateDisplay();
                    logger.log(Level.SEVERE, "Server-FT: invalid SessionID/PacketNum");
		    
                    curfileLen = 0;
            	    remainingBytes = -1;
            	    prevfileLen = 0;

            	    
                    myARQ.resetState();
                    return false;  // don't continue file transfer
                }
                else if (Arrays.equals(fileChunkData, "!*=DuPlIcAtE=*!".getBytes())) { // don't handle repeated packet
                    continue; // Restart loop
                }
                dataBuffer = ByteBuffer.wrap(fileChunkData);

                logger.log(Level.FINE, "Server-FT: MTU: " + myARQ.getMTU() + " Bytes");

                fileChunkDataNoHeader = new byte[myARQ.getMTU()]; // get buffer size for chunk from MTU
                dataBuffer.get(fileChunkDataNoHeader, 0, myARQ.getMTU());

                String asciifileChunkData = new String(fileChunkDataNoHeader);
                logger.log(Level.FINE, "Server-FT: Received: " + asciifileChunkData);
            } catch (TimeoutException | InterruptedException e) {
                throw new RuntimeException(e);
            }

            assert fileLen != null;
            assert cos != null;
            if ((long) myARQ.getMTU() > fileLen.longValue()){ // first paket is Prelast paket because MTU is bigger than FileLen
                if (remainingBytes > 0) { // pre-last packet
                    handlePreLastPaket(fileLen, cos, fileChunkDataNoHeader);
                }
            }

            if ((long) myARQ.getMTU() < fileLen.longValue()) { // first paket is as big as MTU
                if ((curfileLen >= (fileLen.longValue() - (long) myARQ.getMTU())) && (remainingBytes > 0)) { // pre-last packet

                    handlePreLastPaket(fileLen, cos, fileChunkDataNoHeader);
                } else { // data packets where data size = MTU
                    handleFullMTUPaket(fileLen, cos, fileChunkDataNoHeader);
                }
            }
        }
    }

    // Reset data rate display
    public void resetDataRateDisplay(){
        dataRateTimerPause = true;
        System.out.print("\r                                                                                ");
        System.out.print("\r");

        double dataRateDivider = 0;
        if (Objects.equals(UnitStringBit, "Gb")) {
            dataRateDivider = 1_000_000_000;
        }
        else if (Objects.equals(UnitStringBit, "Mb")) {
            dataRateDivider = 1_000_000;
        }
        else if (Objects.equals(UnitStringBit, "kb")) {
            dataRateDivider = 1_000;
        }
        else if (Objects.equals(UnitStringBit, "b")) {
            dataRateDivider = 1;
        }

        logger.log(Level.CONFIG, "Avg DataRate: " + String.format("%.2f",avgDataRate / dataRateDivider) + UnitStringBit + "/s");

        UnitStringBit = "";

        avgDataRate = 0;
        dataRateSum = 0;
        dataRateSamples = 0;
    }

    // Helper method for progress bar
    private String displayBar(int percent) {
        StringBuilder sb = new StringBuilder();

        // x=progressbar length, k=length so far in loop
        int x = percent / 4; // Convert percentage to a scale of 0-25
        sb.append("[");
        for (int k = 0; k < 25; k++) {
            if (x == k) {
                sb.append(">");
            } else {
                sb.append((x <= k) ? " " : "=");
            }
        }
        sb.append("]");

        return sb.toString();
    }

    // TimerTask for Datarate Display
    private TimerTask getTimerTask() {
        TimerTask task = new TimerTask() {
            @Override
            public void run() {
                if (!dataRateTimerPause && logger.getLevel() == Level.CONFIG) { // only show if timer isnt paused and simple log level
                    double datarate = ( (double) (curfileLen - prevfileLen)) * 8;

                    // change divider for different file sizes (B, KB, MB, GB, ...)
                    double datarateDivider = 0;
                    double fileDivider = 0;
                    String UnitStringByte = "";
                    //String UnitStringBit = "";

                    if (datarate >= 1_000_000_000) { // Gigabit
                        datarateDivider = 1_000_000_000;
                        UnitStringBit = "Gb";
                    } else if (datarate >= 1_000_000) { // Megabit
                        datarateDivider = 1_000_000;
                        UnitStringBit = "Mb";
                    } else if (datarate >= 1_000) { // Kilobit
                        datarateDivider = 1_000;
                        UnitStringBit = "Kb";
                    } else { // bit
                        datarateDivider = 1;
                        UnitStringBit = "b";
                    }

                    if (fileLen.longValue() >= 1_000_000_000){ // GB
                        fileDivider = 1_000_000_000;
                        UnitStringByte = "GB";
                    }
                    else if (fileLen.longValue() >= 1_000_000) { // MB
                        fileDivider = 1_000_000;
                        UnitStringByte = "MB";
                    }
                    else if (fileLen.longValue() >= 1_000) { // KB
                        fileDivider = 1_000;
                        UnitStringByte = "KB";
                    } else { // B
                        fileDivider = 1;
                        UnitStringByte = "B";
                    }

                    // Data rate Average
                    dataRateSamples++;
                    dataRateSum = dataRateSum + datarate;
                    avgDataRate = dataRateSum / dataRateSamples;

                    datarate = datarate / datarateDivider;

                    String datarateString = String.format("%.2f", datarate) + UnitStringBit + "/s";

                    double Percent = (((double) curfileLen / fileLen.longValue()) * 100);
                    String PercentString = String.format("%.2f", Percent);
                    String progressBar = displayBar((int) Percent);

                    String curfileLenString = String.format("%.2f", curfileLen / fileDivider);
                    String fileLenString =  String.format("%.2f", fileLen.longValue() / fileDivider) + UnitStringByte;

                    System.out.print("\r                                                                                "); // clear line
		            System.out.print("\r" + PercentString + "% " + progressBar + " @" + datarateString + " " + curfileLenString  + "/" + fileLenString);  // print data rate

                    prevfileLen = curfileLen;
                }
            }
        };
        return task;

    }

    // Functions for handling different paket types
    public void handleFullMTUPaket(UnsignedLong fileLen, CheckedOutputStream cos, byte[] fileChunkDataNoHeader) throws IOException{
        curfileLen = curfileLen + myARQ.getMTU(); // amount of Bytes received
        logger.log(Level.FINE, "Server-FT: CurfileLen: " + curfileLen + " Bytes");

        remainingBytes = fileLen.longValue() - curfileLen; // remaining Bytes to receive
        logger.log(Level.FINE, "Server-FT: RemainingBytes: " + remainingBytes + " Bytes");

        cos.write(fileChunkDataNoHeader, 0, myARQ.getMTU());
    }

    public void handlePreLastPaket(UnsignedLong fileLen, CheckedOutputStream cos, byte[] fileChunkDataNoHeader) throws IOException{
        // calculate difference for last real data packet
        long LastBytesToWrite = fileLen.longValue() - curfileLen;

        remainingBytes = remainingBytes - LastBytesToWrite;
        logger.log(Level.FINE, "Server-FT: PreLastPaket - Remaining Bytes: " + remainingBytes);

        curfileLen = curfileLen + LastBytesToWrite ; // amount of Bytes received
        logger.log(Level.FINE, "Server-FT: CurfileLen: " + curfileLen + " Bytes");

        cos.write(fileChunkDataNoHeader, 0, (int) LastBytesToWrite);

        remainingBytes = 0; // done with file
    }

    public boolean handleLastPaket(FileOutputStream recvFileOFS, CheckedOutputStream cos) throws RuntimeException, IOException, TimeoutException {
        logger.log(Level.FINE, "Server-FT: LastPaket - Remaining Bytes: " + remainingBytes);
        logger.log(Level.FINE, "Server-FT: CurfileLen: " + curfileLen + " Bytes");

        // finale Checksum berechnen
        Checksum CRC32ServerFile = cos.getChecksum();
        long CRC32ValLong = CRC32ServerFile.getValue();
        logger.log(Level.FINE, "Server-FT: Calc FINAL CRC32: " + Long.toHexString(CRC32ValLong).toUpperCase());

        UnsignedInteger CalcCRC32BackToClient = UnsignedInteger.valueOf(CRC32ValLong); // to client

        while (true) {
            // Checksum zurück an Client schicken mit ACK Paket
            byte[] fileChunkData = null; // read last packet with checksum
            try {
                fileChunkData = myARQ.data_ind_req(CalcCRC32BackToClient.intValue());
            } catch (TimeoutException | InterruptedException e) {
                throw new RuntimeException(e);
            }
            if (fileChunkData == null || fileChunkData.length == 0) {
                logger.log(Level.SEVERE, "Server-FT: invalid SessionID/PacketNum");
                myARQ.resetState();
                return false;  // don't continue file transfer
            } else if (Arrays.equals(fileChunkData, "!*=DuPlIcAtE=*!".getBytes())) { // dont handle repeated paket
                continue; // restart loop
            }
            ByteBuffer dataBuffer = ByteBuffer.wrap(fileChunkData);

            dataBuffer.position(0); // read from start again
            int CRC32Int = dataBuffer.getInt();
            UnsignedInteger CRC32Unsigned = UnsignedInteger.fromIntBits(CRC32Int);
            logger.log(Level.FINE, "Server-FT: Recv FINAL CRC32: " + Long.toHexString(CRC32Unsigned.longValue()).toUpperCase());

            if (CRC32Unsigned.longValue() == CRC32ValLong) {
                logger.log(Level.FINE, "Server-FT: Checksum match for entire file! :)");
                logger.log(Level.FINE, "-------------------------------------------");

                cos.close();
                recvFileOFS.close();

                // reset vars
                curfileLen = 0;
                remainingBytes = -1;
                prevfileLen = 0;

                resetDataRateDisplay();
                myARQ.resetState();

                return true;
            } else {
                logger.log(Level.FINE, "Server-FT: Checksum mismatch for entire file! :(");
                logger.log(Level.FINE, "-------------------------------------------");

                cos.close();
                recvFileOFS.close();

                // reset vars
                curfileLen = 0;
                remainingBytes = -1;
                prevfileLen = 0;

                resetDataRateDisplay();

                myARQ.resetState();

                return false;
            }
        }
    }
}
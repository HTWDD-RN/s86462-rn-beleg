import java.io.IOException;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketException;
import java.util.logging.Level;
import java.util.logging.Logger;

/** @author Jörg Vogt */

/*
 * Remarks: UDP-checksum calculation, UDP-Lite RFC 3828
 * UDP checksum is calculated over IP-Pseudo-Header, UDP-Header, UDP-Data
 * No option to disable checksum in JAVA for UDP
 * UDP-Lite is part of Linux-kernel since 2.6.20
 * UDP-Lite support in java not clear
 */

public class FileCopy {
  static int port;
  static int delay;
  static double loss;
  static String dir = "upload/";

  // main program
  public static void main(String[] args) throws IOException, InterruptedException {
    // Prepare Logger
    Logger logger = Logger.getLogger(Logger.GLOBAL_LOGGER_NAME);
    CustomLoggingHandler.prepareLogger(logger);
    /* set logging level
     * Level.CONFIG: default information (incl. RTSP requests)
     * Level.ALL: debugging information (headers, received packages and so on)
     */
    logger.setLevel(Level.CONFIG);
    //logger.setLevel(Level.ALL);

    // Check cmd line args
    if (args.length != 2 && args.length != 4 && args.length != 5) {
      showUsage();
      System.exit(1);
    }

    switch (args[0]) { // Cmd line args
      case "client":
        System.out.println(" ========== FILE COPY - CLIENT ==========");

        String host = "";
        if (args[1].isEmpty()){
          System.out.println("Please specify a host!");
          showUsage();
          System.exit(1);
        }
        else{
          host = args[1];
        }

        if (args[2].isEmpty()){
          System.out.println("Please specify a port!");
          showUsage();
          System.exit(1);
        }
        else{
          port = Integer.parseInt(args[2]);
        }

        String fileName = "";
        if (args[3].isEmpty()){
          System.out.println("Please specify a file!");
          showUsage();
          System.exit(1);
        }
        else{
          fileName = args[3];
        }

        String arqProt;
        if (args[4].isEmpty()){
          System.out.println("Set default protocol");
          arqProt = String.valueOf(1);
        }
        else {
          arqProt = args[4];
        }
        System.out.println("Client started for connection to: " + host + ":" + port);
        sendFile(host, port, fileName, arqProt);
        break;

      case "server":
        System.out.println(" ========== FILE COPY - SERVER ==========");
        if (args[1].isEmpty()){
          System.out.println("Please specify a port!");
          showUsage();
          System.exit(1);
        }
        else {
          port = Integer.parseInt(args[1]);
        }
        if (args.length == 4) { // additional simulated loss, delay
          loss = Double.parseDouble(args[2]);
          delay = Integer.parseInt(args[3]);
        }
        String ip;
        // make connection and system will automatically use correct address that need to be used to reach google
        try (final DatagramSocket socket = new DatagramSocket()){
          socket.connect(InetAddress.getByName("8.8.8.8"), 10002);
          ip = socket.getLocalAddress().getHostAddress();
        }

        System.out.println("Server started at: " + ip + ":" + port);
        handleConnection(port);
        break;
      default:
        System.out.println("Invalid argument: needs to be either 'server' or 'client'");
    }
  }

  // Client-Method for sending file
  private static void sendFile(String host, int port, String fileName, String arq) throws IOException, InterruptedException {
      Logger logger = Logger.getLogger(Logger.GLOBAL_LOGGER_NAME);
      Socket socket = null;
      try {
          socket = new Socket(host, port);
      } catch (SocketException e) {
        System.out.println("Error: " + e.getMessage());
        System.exit(1);
      }
      FileTransfer myFT = new FileTransfer(host, socket, fileName, arq);
      System.out.println("==========================================");

      System.out.println("Client-AW: Requesting file transfer...");
      boolean c = myFT.file_req(); // request to send file
      long startTime = System.currentTimeMillis();
      if (c) {
          System.out.println("Client-AW: Sending file...");
          boolean ret = myFT.file_send(fileName);
          if (ret) {
              long endTime = System.currentTimeMillis();
              // calc elapsed time
              long durationInMillis = endTime - startTime;
              double durationInSeconds = durationInMillis / 1000.0;

              System.out.println("Time: " + durationInSeconds + " sec");
              System.out.println("Client-AW: File sent.");
              System.exit(0);
          } else {
              System.out.println("Client-AW: File could not be sent. Reached max. number of retries for ACK.");
              System.exit(1);
          }
      } else {
          System.out.println("Client-AW: Abort because of maximum retransmission. Make sure the server exists and listens on the specified port.");
          System.exit(1);
      }
  }

  // Server-Method for receiving file
  private static void handleConnection(int port) throws IOException, InterruptedException {
    // establish connection
    Socket socket = null;
    try {
      socket = new Socket(port, loss, delay);
    } catch (SocketException e) {
      System.out.println("Error: " + e.getMessage());
      System.exit(1);
    }

    FileTransfer myFT = new FileTransfer(socket, dir);

    System.out.println("==========================================");
    do {
      System.out.println("Server-AW: Waiting for new connection...");
      if (myFT.file_init()){
        System.out.println("Server-AW: file received");
      }
      else{
        System.out.println("Server-AW: file receive abort (time out)");
      }
      System.out.println("==========================================");
    } while (true);
  }

  private static void showUsage(){
    System.out.println("Usage: FileCopy server port [loss] [delay]");
    System.out.println("Usage: FileCopy client host port file protocol");
  }
}

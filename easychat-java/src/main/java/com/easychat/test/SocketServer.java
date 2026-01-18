package com.easychat.test;

import java.io.*;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.HashMap;
import java.util.Map;

public class SocketServer {
    public static void main(String[] args) {
        ServerSocket server = null;
        Map<String,Socket> CLIENT_MAP = new HashMap<>();
        try{
            server=new ServerSocket(1034);
            System.out.println("service start");
            while(true){
                Socket socket=server.accept();
                String ip=socket.getInetAddress().getHostAddress();

                System.out.println("ip:"+ip+"port:"+socket.getPort());
                String clientKey = ip+":"+socket.getPort();
                CLIENT_MAP.put(clientKey,socket);
                new Thread(()->{

                    while(true){
                        try {
                            InputStream inputStream =  socket.getInputStream();
                            InputStreamReader inputStreamReader = new InputStreamReader(inputStream,"utf-8");
                            BufferedReader bufferedReader = new BufferedReader(inputStreamReader);

                            String readData = bufferedReader.readLine();
                            System.out.println("shoudao"+readData);

                           CLIENT_MAP.forEach((k,v)->{
                               try {
                                   OutputStream outputStream = v.getOutputStream();
                                   PrintWriter printWriter = new PrintWriter(new OutputStreamWriter(outputStream,"utf-8"));
                                   printWriter.println(v.getPort()+":"+readData);
                               } catch (IOException e) {
                                  e.printStackTrace();
                               }
                           });
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }

                }).start();

            }


        }catch(Exception e){
            e.printStackTrace();
        }
    }
}

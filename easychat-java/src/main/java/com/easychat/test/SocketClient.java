package com.easychat.test;

import java.io.*;
import java.net.Socket;
import java.util.Scanner;

public class SocketClient {
    public static void main(String[] args) {
        Socket socket = null;
        try{
            socket = new Socket("127.0.0.1",1034);

            OutputStream outputStream = socket.getOutputStream();
            PrintWriter printWriter = new PrintWriter(outputStream);

            System.out.println("shuruneirong");

            new Thread(()->{
                while(true){
                    Scanner scanner = new Scanner(System.in);
                    String input = scanner.nextLine();

                    printWriter.println(input);
                    printWriter.flush();
                }
                }).start();

            InputStream inputStream =  socket.getInputStream();
            InputStreamReader inputStreamReader = new InputStreamReader(inputStream,"utf-8");
            BufferedReader bufferedReader = new BufferedReader(inputStreamReader);

            new Thread(()->{
                while(true){
                    try{
                        String readData =  bufferedReader.readLine();
                        System.out.println("shoudao"+readData);
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            }).start();
        }catch(Exception e){
          e.printStackTrace();
        }
    }
}

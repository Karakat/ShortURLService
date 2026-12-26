package com.clck;

import com.clck.cli.CliHandler;

public class Main {
    public static void main(String[] args) {
        System.setProperty("file.encoding", "UTF-8");
        System.setProperty("sun.jnu.encoding", "UTF-8");
        CliHandler.main(args);
    }
}
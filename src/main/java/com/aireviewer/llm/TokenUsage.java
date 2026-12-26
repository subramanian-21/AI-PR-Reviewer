package com.aireviewer.llm;

public class TokenUsage {

    private int total;

    public synchronized void add(int tokens) {
        total += Math.max(0, tokens);
    }

    public synchronized int getTotal() {
        return total;
    }
}

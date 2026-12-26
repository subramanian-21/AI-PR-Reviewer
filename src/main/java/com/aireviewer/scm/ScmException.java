package com.aireviewer.scm;

public class ScmException extends RuntimeException {

    private final int status;

    public ScmException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}

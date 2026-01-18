package com.easychat.exception;

import com.easychat.entity.enums.ResponseCodeEnum;

public class BusinessException extends RuntimeException {
    private ResponseCodeEnum codeEnum;
    private Integer code;
    private String message;
    public BusinessException(String message,Throwable e){
          super(message,e);
          this.message=message;
    }
    public BusinessException(String message){
        super(message);
        this.message=message;
    }
    public BusinessException(Throwable e){super(e);}
    public BusinessException(ResponseCodeEnum codeEnum){
        super(codeEnum.getMsg());
        this.codeEnum=codeEnum;
        this.code=codeEnum.getCode();
        this.message=codeEnum.getMsg();
    }

    public ResponseCodeEnum getCodeEnum() {
        return codeEnum;
    }

    @Override
    public String getMessage() {
        return message;
    }

    public Integer getCode() {
        return code;
    }
    @Override
    public Throwable fillInStackTrace() {
        return this;
    }
}

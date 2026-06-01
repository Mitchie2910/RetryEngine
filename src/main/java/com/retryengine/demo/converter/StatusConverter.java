package com.retryengine.demo.converter;

import com.retryengine.demo.enms.Status;
import org.springframework.core.convert.converter.Converter;
import org.springframework.stereotype.Component;

@Component
public class StatusConverter implements Converter<String, Status> {
    @Override
    public Status convert(String source) {
        return Status.valueOf(source.trim().toUpperCase());
    }
}

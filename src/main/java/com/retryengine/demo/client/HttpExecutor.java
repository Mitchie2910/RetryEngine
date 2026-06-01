package com.retryengine.demo.client;

import com.retryengine.demo.entity.Request;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class HttpExecutor {

    private final RestClient restClient;

    public HttpExecutor(RestClient.Builder builder) {
        this.restClient = builder
                .defaultStatusHandler(
                        HttpStatusCode::isError,
                        ((request, response) ->
                        {})
                )
                .build();
    }

    public ResponseEntity<String> execute(Request request){
        return switch (request.getMethod()){
            case GET -> getMethod(request);
            case POST -> postMethod(request);
            case DELETE -> deleteMethod(request);
            case PUT -> putMethod(request);
        };
    }

    private ResponseEntity<String> getMethod(Request request){

        return restClient.get()
                .uri(request.getUrl())
                .retrieve()
                .toEntity(String.class);


    }

    private ResponseEntity<String> postMethod(Request request){
        String body = request.getBody() != null ? request.getBody() : "";
        return restClient.post()
                .uri(request.getUrl())
                .header("Content-Type", "application/json")
                .body(body)
                .retrieve()
                .toEntity(String.class);
    }

    private ResponseEntity<String> deleteMethod(Request request){
        return restClient.delete()
                .uri(request.getUrl())
                .retrieve()
                .toEntity(String.class);
    }

    private ResponseEntity<String> putMethod(Request request){
        return restClient.put()
                .uri(request.getUrl())
                .header("Content-Type", "application/json")
                .body(request.getBody())
                .retrieve()
                .toEntity(String.class);
    }
}

package io.quarkiverse.openapi.generator.it.security;

import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.core.Response;

import org.eclipse.microprofile.rest.client.inject.RestClient;

@Path("/token_propagation")
public class TokenPropagationResource {

    @RestClient
    org.acme.externalservice1.api.DefaultApi defaultApi1;

    @RestClient
    org.acme.externalservice2.api.DefaultApi defaultApi2;

    @RestClient
    org.acme.externalservice3.api.DefaultApi defaultApi3;

    @RestClient
    org.acme.externalservice4.api.DefaultApi defaultApi4;

    @RestClient
    org.acme.externalservice5.api.DefaultApi defaultApi5;

    @RestClient
    org.acme.externalservice6.api.DefaultApi defaultApi6;

    @POST
    @Path("service1")
    public Response service1() {
        return Response.fromResponse(defaultApi1.executeQuery1()).build();
    }

    @POST
    @Path("service2")
    public Response service2() {
        return Response.fromResponse(defaultApi2.executeQuery2()).build();
    }

    @POST
    @Path("service3")
    public Response service3() {
        return Response.fromResponse(defaultApi3.executeQuery3()).build();
    }

    @POST
    @Path("service4")
    public Response service4() {
        return Response.fromResponse(defaultApi4.executeQuery4()).build();
    }

    @POST
    @Path("service5")
    public Response service5() {
        return Response.fromResponse(defaultApi5.executeQuery5()).build();
    }

    @POST
    @Path("service6")
    public Response service6() {
        return Response.fromResponse(defaultApi6.executeQuery6()).build();
    }
}

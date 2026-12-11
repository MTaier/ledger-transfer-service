package com.springboot.accounts_service.infra.openapi;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.LinkedHashMap;
import java.util.Map;

// Respostas de erro reutilizadas pelos controllers com @ApiResponse(ref = "...").
// Cada uma lista, como exemplos, os erros possíveis daquele status no endpoint.
@Configuration
public class OpenApiConfigurations {

    public static final String BEARER_AUTH = "bearerAuth";

    private static final String PROBLEM_JSON = "application/problem+json";

    @Bean
    public OpenAPI openAPI() {
        var components = new Components()
                .addSecuritySchemes(BEARER_AUTH, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")
                        .description("Token devolvido pelo POST /auth/login. Informe só o token, sem o prefixo Bearer."));

        components.addSchemas("ProblemDetail", new ObjectSchema()
                .description("Erro no formato ProblemDetail (RFC 9457)")
                .addProperty("type", new StringSchema().example("about:blank"))
                .addProperty("title", new StringSchema().example("Account not found"))
                .addProperty("status", new IntegerSchema().example(404))
                .addProperty("detail", new StringSchema().example("Account not found."))
                .addProperty("instance", new StringSchema().example("/accounts/42"))
                .addProperty("errors", new ObjectSchema()
                        .description("Só no 400 Invalid data: mensagem de cada campo inválido")
                        .additionalProperties(new StringSchema())));

        components.addResponses("InvalidData", problem(
                "Dados inválidos no corpo da requisição",
                example("Invalid data", "Campo obrigatório vazio ou fora do formato", invalidData("amount", "must be greater than 0"))));

        components.addResponses("InvalidRequestParameter", problem(
                "Parâmetro de rota inválido, como um id que não é número",
                example("Invalid request parameter", "Id que não é número", 400,
                        "Invalid request parameter", "The request contains an invalid parameter.")));

        components.addResponses("AccountCreationBadRequest", problem(
                "Dados inválidos ou CPF com dígitos verificadores errados",
                example("Invalid data", "Campo obrigatório vazio ou CPF fora do formato", invalidData("document", "must match \"^\\d{3}\\.?\\d{3}\\.?\\d{3}-?\\d{2}$\"")),
                example("Invalid CPF", "CPF com dígitos verificadores inválidos", 400,
                        "Invalid CPF", "Invalid CPF.")));

        components.addResponses("TransferBadRequest", problem(
                "Dados inválidos ou header Idempotency-Key ausente ou inválido",
                example("Invalid data", "Valor zero, negativo ou com mais de 2 casas", invalidData("amount", "must be greater than 0")),
                example("Missing required header", "Header Idempotency-Key ausente", 400,
                        "Missing required header", "The required header 'Idempotency-Key' is missing."),
                example("Invalid Idempotency-Key", "Header Idempotency-Key que não é UUID", 400,
                        "Invalid Idempotency-Key", "The header 'Idempotency-Key' must contain a valid UUID.")));

        components.addResponses("Unauthorized", problem(
                "Token ausente, malformado, expirado ou assinado com outro segredo",
                example("Unauthorized", "Sem token ou com token inválido", 401,
                        "Unauthorized", "Authentication is required or the provided token is invalid.")));

        components.addResponses("InvalidCredentials", problem(
                "E-mail inexistente ou senha errada (a resposta é a mesma nos dois casos)",
                example("Invalid credentials", "E-mail ou senha errados", 401,
                        "Invalid credentials", "Invalid email or password.")));

        components.addResponses("EmailAlreadyExists", problem(
                "E-mail já cadastrado",
                example("Email already exists", "E-mail já cadastrado", 409,
                        "Email already exists", "A user with this email address already exists.")));

        components.addResponses("AccountCreationConflict", problem(
                "CPF já cadastrado ou usuário que já tem conta",
                example("CPF already registered", "CPF já usado por outra conta", 409,
                        "CPF already registered", "An account with this CPF already exists."),
                example("Account already exists", "O usuário do token já tem uma conta", 409,
                        "Account already exists", "This user already has an account.")));

        components.addResponses("AccountNotFound", problem(
                "Conta inexistente, de outro usuário ou a conta caixa",
                example("Account not found", "Conta que o usuário não enxerga", 404,
                        "Account not found", "Account not found.")));

        components.addResponses("TransferAccountNotFound", problem(
                "Origem que não é do usuário ou destino inexistente",
                example("Source account not found", "Origem inexistente ou de outro usuário", 404,
                        "Account not found", "Source account not found."),
                example("Destination account not found", "Destino inexistente ou conta caixa", 404,
                        "Account not found", "Destination account not found.")));

        components.addResponses("TransferNotFound", problem(
                "Transferência inexistente ou de que o usuário não participa",
                example("Transfer not found", "Transferência que o usuário não enxerga", 404,
                        "Transfer not found", "Transfer not found.")));

        components.addResponses("TransferUnprocessable", problem(
                "Regra de negócio violada",
                example("Invalid transfer", "Origem igual ao destino", 422,
                        "Invalid transfer", "Source and destination accounts must be different."),
                example("Insufficient balance", "Saldo insuficiente na origem", 422,
                        "Insufficient balance", "Insufficient funds to complete this transfer."),
                example("Account not active", "Origem ou destino inativa ou bloqueada", 422,
                        "Account not active", "Source account is inactive or blocked."),
                example("Idempotency-Key reused", "Chave já usada com outro corpo ou por outro usuário", 422,
                        "Idempotency-Key reused", "The Idempotency-Key has already been used with a different request.")));

        components.addResponses("DepositUnprocessable", problem(
                "Conta de destino inativa ou bloqueada",
                example("Account not active", "Conta inativa ou bloqueada", 422,
                        "Account not active", "Account not active.")));

        components.addResponses("AccountTemporarilyUnavailable", problem(
                "Conta ocupada por outra operação por mais de 5 segundos; a requisição pode ser repetida",
                example("Account temporarily unavailable", "Tempo máximo de espera pela trava estourado", 409,
                        "Account temporarily unavailable", "The account is temporarily unavailable. Please try again later.")));

        return new OpenAPI()
                .info(new Info()
                        .title("Conta digital")
                        .version("v1")
                        .description("""
                                API de conta digital com ledger, transferências atômicas e idempotentes.

                                Para usar: cadastre um usuário em `POST /users`, faça login em `POST /auth/login`, \
                                clique em **Authorize** e cole o token. Depois crie a conta em `POST /accounts`.

                                Todos os erros seguem o formato ProblemDetail (RFC 9457).""")
                        .license(new License().name("MIT")))
                .components(components)
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
    }

    @SafeVarargs
    private static ApiResponse problem(String description, Map.Entry<String, Example>... examples) {
        var exampleMap = new LinkedHashMap<String, Example>();
        for (var entry : examples) {
            exampleMap.put(entry.getKey(), entry.getValue());
        }

        var mediaType = new MediaType()
                .schema(new Schema<>().$ref("#/components/schemas/ProblemDetail"))
                .examples(exampleMap);

        return new ApiResponse()
                .description(description)
                .content(new Content().addMediaType(PROBLEM_JSON, mediaType));
    }

    private static Map.Entry<String, Example> example(String name, String summary, int status, String title, String detail) {
        var value = new LinkedHashMap<String, Object>();
        value.put("type", "about:blank");
        value.put("title", title);
        value.put("status", status);
        value.put("detail", detail);

        return Map.entry(name, new Example().summary(summary).value(value));
    }

    private static Map.Entry<String, Example> example(String name, String summary, Map<String, Object> value) {
        return Map.entry(name, new Example().summary(summary).value(value));
    }

    private static Map<String, Object> invalidData(String field, String message) {
        var value = new LinkedHashMap<String, Object>();
        value.put("type", "about:blank");
        value.put("title", "Invalid data");
        value.put("status", 400);
        value.put("detail", "Invalid request content.");
        value.put("errors", Map.of(field, message));
        return value;
    }
}

package com.marealerta.backend;

import com.jayway.jsonpath.JsonPath;
import com.marealerta.backend.checklist.model.ItemChecklist;
import com.marealerta.backend.checklist.repository.ItemChecklistRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@EnabledIf("isPostgresAvailable")
class BackendApplicationTests {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ItemChecklistRepository itemChecklistRepository;

	static boolean isPostgresAvailable() {
		try (Socket socket = new Socket()) {
			socket.connect(new InetSocketAddress("localhost", 5432), 500);
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	@Test
	@DisplayName("carrega o contexto com migrations Flyway")
	void contextLoads() {
	}

	@Test
	void registraUsuarioERetornaToken() throws Exception {
		String email = uniqueEmail();

		mockMvc.perform(post("/auth/registro")
				.contentType(MediaType.APPLICATION_JSON)
				.content(registrationPayload(email, "senha-segura")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.token").isNotEmpty());
	}

	@Test
	void rejeitaEmailJaCadastrado() throws Exception {
		String email = uniqueEmail();
		String payload = registrationPayload(email, "senha-segura");

		mockMvc.perform(post("/auth/registro").contentType(MediaType.APPLICATION_JSON).content(payload))
				.andExpect(status().isCreated());
		mockMvc.perform(post("/auth/registro").contentType(MediaType.APPLICATION_JSON).content(payload))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Este e-mail já está cadastrado. Faça login ou utilize outro endereço."));
	}

	@Test
	void rejeitaCadastroComSenhaCurta() throws Exception {
		mockMvc.perform(post("/auth/registro")
				.contentType(MediaType.APPLICATION_JSON)
				.content(registrationPayload(uniqueEmail(), "curta")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.path").value("/auth/registro"));
	}

	@Test
	void autenticaComCredenciaisValidas() throws Exception {
		String email = uniqueEmail();
		mockMvc.perform(post("/auth/registro")
				.contentType(MediaType.APPLICATION_JSON)
				.content(registrationPayload(email, "senha-segura")))
				.andExpect(status().isCreated());

		mockMvc.perform(post("/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"senha\":\"senha-segura\"}".formatted(email)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.token").isNotEmpty());
	}

	@Test
	void rejeitaCredenciaisInvalidas() throws Exception {
		mockMvc.perform(post("/auth/login")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"inexistente@example.com\",\"senha\":\"senha-segura\"}"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.message").value("E-mail ou senha incorretos. Confira os dados e tente novamente."));
	}

	@Test
	void permiteRotasSemToken() throws Exception {
		mockMvc.perform(get("/alertas"))
				.andExpect(status().isOk());
	}

	@Test
	void aceitaTokenEmRotaProtegida() throws Exception {
		MvcResult registration = mockMvc.perform(post("/auth/registro")
				.contentType(MediaType.APPLICATION_JSON)
				.content(registrationPayload(uniqueEmail(), "senha-segura")))
				.andExpect(status().isCreated())
				.andReturn();
		String token = com.jayway.jsonpath.JsonPath.read(registration.getResponse().getContentAsString(), "$.token");

		mockMvc.perform(get("/alertas").header("Authorization", "Bearer " + token))
				.andExpect(status().isOk());
	}

	@Test
	@DisplayName("executa onboarding em 2 etapas com campos e aliases do frontend (/cadastro -> /estabelecimento)")
	void deveExecutarOnboardingEmDuasEtapasComCamposDoFrontend() throws Exception {
		String email = uniqueEmail();
		String cnpj = UUID.randomUUID().toString().replaceAll("[^0-9]", "").substring(0, 14);

		String etapa1Payload = """
				{
				  "email": "%s",
				  "senha": "SenhaForte2024!",
				  "estabelecimento": {
				    "name": "Mercearia do Ver-o-Peso",
				    "cnpj": "%s",
				    "neighborhood": "Campina"
				  }
				}
				""".formatted(email, cnpj);

		MvcResult etapa1Result = mockMvc.perform(post("/auth/registro")
				.contentType(MediaType.APPLICATION_JSON)
				.content(etapa1Payload))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.token").isNotEmpty())
				.andExpect(jsonPath("$.estabelecimentoId").isNumber())
				.andReturn();

		String token = com.jayway.jsonpath.JsonPath.read(etapa1Result.getResponse().getContentAsString(), "$.token");
		Number estabIdNum = com.jayway.jsonpath.JsonPath.read(etapa1Result.getResponse().getContentAsString(), "$.estabelecimentoId");
		Long estabId = estabIdNum.longValue();

		String etapa2Payload = """
				{
				  "owner": "Maria",
				  "street": "Travessa Visconde de Souza Franco (Doca)",
				  "number": "742",
				  "type": "Mercado",
				  "days": ["Seg", "Ter", "Qua", "Qui", "Sex", "Sáb"],
				  "opening": "07:30",
				  "closing": "19:00",
				  "criticalItems": ["Freezer no chão", "Estoque de secos"]
				}
				""";

		mockMvc.perform(put("/estabelecimento/" + estabId)
				.header("Authorization", "Bearer " + token)
				.contentType(MediaType.APPLICATION_JSON)
				.content(etapa2Payload))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.nome").value("Mercearia do Ver-o-Peso"))
				.andExpect(jsonPath("$.responsavel").value("Maria"))
				.andExpect(jsonPath("$.owner").value("Maria"))
				.andExpect(jsonPath("$.logradouro").value("Travessa Visconde de Souza Franco (Doca)"))
				.andExpect(jsonPath("$.street").value("Travessa Visconde de Souza Franco (Doca)"))
				.andExpect(jsonPath("$.numero").value("742"))
				.andExpect(jsonPath("$.number").value("742"))
				.andExpect(jsonPath("$.tipoNegocio").value("MERCADO"))
				.andExpect(jsonPath("$.type").value("MERCADO"))
				.andExpect(jsonPath("$.horarioAbertura").value("07:30"))
				.andExpect(jsonPath("$.opening").value("07:30"))
				.andExpect(jsonPath("$.horarioFechamento").value("19:00"))
				.andExpect(jsonPath("$.closing").value("19:00"))
				.andExpect(jsonPath("$.dias").isArray())
				.andExpect(jsonPath("$.days").isArray())
				.andExpect(jsonPath("$.itensCriticos[0]").value("Freezer no chão"))
				.andExpect(jsonPath("$.criticalItems[1]").value("Estoque de secos"));

		mockMvc.perform(get("/estabelecimento/me")
				.header("Authorization", "Bearer " + token))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(estabId))
				.andExpect(jsonPath("$.owner").value("Maria"))
				.andExpect(jsonPath("$.dias").isArray())
				.andExpect(jsonPath("$.itensCriticos").isArray());
	}

	@Test
	void alternaEDesfazStatusDoChecklistPersistido() throws Exception {
		String cadastro = cadastrarConta();
		String auth = "Bearer " + JsonPath.<String>read(cadastro, "$.token");
		Number estabelecimento = JsonPath.read(cadastro, "$.estabelecimentoId");
		List<ItemChecklist> itens = itemChecklistRepository
				.findByEstabelecimentoIdOrderByOrdemAsc(estabelecimento.longValue());
		assertThat(itens).hasSizeGreaterThanOrEqualTo(3);
		itemChecklistRepository.deleteAllInBatch(itens.subList(3, itens.size()));

		for (ItemChecklist item : itens.subList(0, 2)) {
			mockMvc.perform(patch("/checklists/{id}/toggle", item.getId()).header("Authorization", auth))
					.andExpect(status().isOk())
					.andExpect(jsonPath("$.status").value("CONCLUIDO"));
		}
		Long ultimo = itens.get(2).getId();
		mockMvc.perform(patch("/checklists/{id}/toggle", ultimo).header("Authorization", auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("CONCLUIDO"));
		mockMvc.perform(get("/checklists/resumo").header("Authorization", auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.totalItens").value(3))
				.andExpect(jsonPath("$.concluidos").value(3))
				.andExpect(jsonPath("$.progressoFormatado").value("100%"))
				.andExpect(jsonPath("$.prontoParaInundacao").value(true));

		mockMvc.perform(patch("/checklists/{id}/toggle", ultimo).header("Authorization", auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("PENDENTE"));
		mockMvc.perform(get("/checklists/resumo").header("Authorization", auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.concluidos").value(2))
				.andExpect(jsonPath("$.pendentes").value(1))
				.andExpect(jsonPath("$.progressoFormatado").value("67%"))
				.andExpect(jsonPath("$.prontoParaInundacao").value(false));
	}

	@Test
	void geraChecklistPadraoRepetidamenteSemDuplicarItens() throws Exception {
		String cadastro = cadastrarConta();
		String auth = "Bearer " + JsonPath.<String>read(cadastro, "$.token");
		Number estabelecimento = JsonPath.read(cadastro, "$.estabelecimentoId");
		List<ItemChecklist> itensIniciais = itemChecklistRepository
				.findByEstabelecimentoIdOrderByOrdemAsc(estabelecimento.longValue());
		assertThat(itensIniciais).isNotEmpty();

		mockMvc.perform(post("/checklists/gerar-padrao").header("Authorization", auth))
				.andExpect(status().isCreated());
		mockMvc.perform(post("/checklists/gerar-padrao").header("Authorization", auth))
				.andExpect(status().isCreated());

		List<ItemChecklist> itensFinais = itemChecklistRepository
				.findByEstabelecimentoIdOrderByOrdemAsc(estabelecimento.longValue());
		assertThat(itensFinais).extracting(ItemChecklist::getTitulo).doesNotHaveDuplicates();
		assertThat(itensFinais).extracting(ItemChecklist::getId)
				.containsExactlyElementsOf(itensIniciais.stream().map(ItemChecklist::getId).toList());
	}

	@Test
	void atualizaChecklistPadraoAoMudarTipoEPreservaItemPersonalizado() throws Exception {
		String cadastro = cadastrarConta();
		String auth = "Bearer " + JsonPath.<String>read(cadastro, "$.token");
		Number estabelecimento = JsonPath.read(cadastro, "$.estabelecimentoId");
		String tituloPersonalizado = "Mover embalagens retornáveis para o mezanino";
		String item = mockMvc.perform(post("/checklists")
				.header("Authorization", auth)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"estabelecimentoId":%s,"titulo":"%s","status":"CONCLUIDO"}
						""".formatted(estabelecimento, tituloPersonalizado)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andReturn().getResponse().getContentAsString();
		Number itemId = JsonPath.read(item, "$.id");

		mockMvc.perform(put("/estabelecimento/{id}", estabelecimento)
				.header("Authorization", auth)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"tipoNegocio":"PADARIA"}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.tipoNegocio").value("PADARIA"));

		List<ItemChecklist> itensFinais = itemChecklistRepository
				.findByEstabelecimentoIdOrderByOrdemAsc(estabelecimento.longValue());
		assertThat(itensFinais).extracting(ItemChecklist::getTitulo)
				.contains(tituloPersonalizado, "Elevar sacarias de farinha e insumos secos")
				.doesNotContain("Elevar freezers e refrigeradores")
				.doesNotHaveDuplicates();
		mockMvc.perform(get("/checklists/{id}", itemId).header("Authorization", auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.titulo").value(tituloPersonalizado))
				.andExpect(jsonPath("$.status").value("CONCLUIDO"));
	}

	@Test
	void registraOcorrenciaERecuperaProtocoloPersistido() throws Exception {
		String conta = cadastrarConta();
		String auth = "Bearer " + JsonPath.<String>read(conta, "$.token");
		Number estabelecimento = JsonPath.read(conta, "$.estabelecimentoId");
		String registro = registrarOcorrencia(auth);
		String protocolo = JsonPath.read(registro, "$.protocolo");
		Number id = JsonPath.read(registro, "$.id");
		Number vinculo = JsonPath.read(registro, "$.estabelecimentoId");
		assertThat(vinculo.longValue()).isEqualTo(estabelecimento.longValue());
		assertThat(protocolo).isNotBlank();

		mockMvc.perform(get("/ocorrencias/protocolo/{protocolo}", protocolo).header("Authorization", auth))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.protocolo").value(protocolo))
				.andExpect(jsonPath("$.estabelecimentoId").value(estabelecimento));
	}

	@Test
	void restringeConsultaDeOcorrenciaAoProprietarioAutenticado() throws Exception {
		String authA = "Bearer " + JsonPath.<String>read(cadastrarConta(), "$.token");
		String authB = "Bearer " + JsonPath.<String>read(cadastrarConta(), "$.token");
		Number id = JsonPath.read(registrarOcorrencia(authB), "$.id");

		mockMvc.perform(get("/ocorrencias/{id}", id).header("Authorization", authB))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id));
		mockMvc.perform(get("/ocorrencias/{id}", id).header("Authorization", authA))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.titulo").doesNotExist())
				.andExpect(jsonPath("$.estabelecimentoId").doesNotExist());
		mockMvc.perform(get("/ocorrencias/{id}", id))
				.andExpect(status().isUnauthorized());
	}

	private String cadastrarConta() throws Exception {
		return mockMvc.perform(post("/auth/registro")
				.contentType(MediaType.APPLICATION_JSON)
				.content(registrationPayload(uniqueEmail(), "senha-segura")))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.token").isNotEmpty())
				.andReturn().getResponse().getContentAsString();
	}

	private String registrarOcorrencia(String auth) throws Exception {
		return mockMvc.perform(post("/ocorrencias")
				.header("Authorization", auth)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"titulo":"Alagamento Doca","dataOcorrencia":"2026-10-12","horaInicio":"14:30:00"}
						"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andReturn().getResponse().getContentAsString();
	}

	private String uniqueEmail() {
		return "user-" + UUID.randomUUID() + "@example.com";
	}

	private String registrationPayload(String email, String password) {
		return """
				{ "email": "%s", "senha": "%s", "estabelecimento": {
				  "nome": "Mercado Central", "documento": "%s", "tipoNegocio": "MERCADO",
				  "responsavel": "Maria Silva", "bairro": "MARCO",
				  "logradouro": "Rua das Flores", "numero": "10"
				} }
				""".formatted(email, password,
						UUID.randomUUID().toString().replaceAll("[^0-9]", "").substring(0, 11));
	}

}

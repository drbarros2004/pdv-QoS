package net.originmobi.pdv.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;

import java.lang.reflect.Field;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.Map;

import javax.persistence.EntityManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.junit4.SpringRunner;
import org.springframework.transaction.annotation.Transactional;

import net.originmobi.pdv.enumerado.caixa.CaixaTipo;
import net.originmobi.pdv.enumerado.caixa.EstiloLancamento;
import net.originmobi.pdv.enumerado.caixa.TipoLancamento;
import net.originmobi.pdv.model.Caixa;
import net.originmobi.pdv.model.CaixaLancamento;
import net.originmobi.pdv.model.Usuario;
import net.originmobi.pdv.singleton.Aplicacao;

/**
 * Integração de CaixaService com o MySQL do Docker, incluindo o trigger que atualiza o saldo do caixa.
 * Cada teste roda numa transação desfeita no fim.
 */
@RunWith(SpringRunner.class)
@SpringBootTest
@Transactional
public class CaixaServiceIntegrationTest {

	private static final String USUARIO = "gerente";
	private static final String SENHA_DO_USUARIO = "123"; // senha do gerente no seed

	@Autowired
	private CaixaService caixaService;

	@Autowired
	private CaixaLancamentoService lancamentoService;

	@Autowired
	private UsuarioService usuarioService;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private EntityManager entityManager;

	private long codigoDoUsuario;

	@Before
	public void preparar() throws Exception {
		SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(USUARIO, "naoUtilizada"));

		// Aplicacao guarda o primeiro usuário que pediu; outro teste pode ter deixado outro
		Field instancia = Aplicacao.class.getDeclaredField("aplicacao");
		instancia.setAccessible(true);
		instancia.set(null, null);

		codigoDoUsuario = jdbc.queryForObject("select codigo from usuario where user = ?", Long.class, USUARIO);

		// fecha os caixas abertos pelos testes manuais; o rollback desfaz
		jdbc.update("update caixa set data_fechamento = now() where data_fechamento is null");
	}

	@After
	public void finalizar() {
		SecurityContextHolder.clearContext();
	}

	@Test
	public void abrirCaixaComValorLancaSaldoInicialEOTriggerAtualizaOTotal() {
		long codigo = caixaService.cadastro(caixa(CaixaTipo.CAIXA, 50.0, ""));
		sincroniza();

		Map<String, Object> caixa = linhaDoCaixa(codigo);
		assertEquals("Caixa diário", caixa.get("descricao"));
		assertEquals(50.0, numero(caixa, "valor_abertura"), 0.001);
		assertEquals(50.0, numero(caixa, "valor_entrada"), 0.001);
		assertEquals(50.0, numero(caixa, "valor_total"), 0.001);
		assertEquals(codigoDoUsuario, ((Number) caixa.get("usuario_codigo")).longValue());
		assertEquals(Date.valueOf(LocalDate.now()), caixa.get("data_cadastro"));
		assertNull(caixa.get("data_fechamento"));

		Map<String, Object> lancamento = jdbc.queryForMap("select * from caixa_lancamento where caixa_codigo = ?", codigo);
		assertEquals("Abertura de caixa", lancamento.get("observacao"));
		assertEquals("SALDOINICIAL", lancamento.get("tipo"));
		assertEquals("ENTRADA", lancamento.get("estilo"));
		assertEquals(50.0, numero(lancamento, "valor"), 0.001);
	}

	@Test
	public void abrirCaixaComValorZeroNaoLancaEFicaComTotalZero() {
		long codigo = caixaService.cadastro(caixa(CaixaTipo.CAIXA, 0.0, ""));
		sincroniza();

		assertEquals(0.0, numero(linhaDoCaixa(codigo), "valor_total"), 0.001);
		assertEquals(0, quantidadeDeLancamentos(codigo));
	}

	@Test
	public void abrirCaixaComOutroCaixaAbertoNaoGravaNada() {
		long aberto = insere("insert into caixa (descricao, valor_abertura, valor_total, tipo, usuario_codigo, data_cadastro) "
				+ "values ('Caixa já aberto', 0, 0, 'CAIXA', ?, curdate())", codigoDoUsuario);
		int caixasAntes = jdbc.queryForObject("select count(*) from caixa", Integer.class);

		try {
			caixaService.cadastro(caixa(CaixaTipo.CAIXA, 10.0, ""));
			fail("Era esperado recusar a abertura com outro caixa aberto");
		} catch (IllegalStateException e) {
			assertEquals("Existe caixa de dias anteriores em aberto, favor verifique", e.getMessage());
		}
		sincroniza();

		assertEquals(caixasAntes, (int) jdbc.queryForObject("select count(*) from caixa", Integer.class));
		assertEquals(0, quantidadeDeLancamentos(aberto));
	}

	@Test
	public void totalDoCaixaEAberturaMaisEntradasMenosSaidas() {
		long codigo = caixaService.cadastro(caixa(CaixaTipo.CAIXA, 100.0, ""));
		sincroniza();

		lancamentoService.lancamento(lancamento(codigo, TipoLancamento.SUPRIMENTO, EstiloLancamento.ENTRADA, 30.0));
		sincroniza();
		lancamentoService.lancamento(lancamento(codigo, TipoLancamento.SANGRIA, EstiloLancamento.SAIDA, 20.0));
		sincroniza();

		Map<String, Object> caixa = linhaDoCaixa(codigo);
		assertEquals(130.0, numero(caixa, "valor_entrada"), 0.001);
		assertEquals(20.0, numero(caixa, "valor_saida"), 0.001);
		assertEquals(110.0, numero(caixa, "valor_total"), 0.001);
		assertEquals(3, quantidadeDeLancamentos(codigo));
	}

	@Test
	public void fecharCaixaComSenhaCorretaGravaOTotalAtualizadoPeloTrigger() {
		long codigo = caixaService.cadastro(caixa(CaixaTipo.CAIXA, 80.0, ""));
		sincroniza();

		String mensagem = caixaService.fechaCaixa(codigo, SENHA_DO_USUARIO);
		sincroniza();

		assertEquals("Caixa fechado com sucesso", mensagem);
		Map<String, Object> caixa = linhaDoCaixa(codigo);
		assertNotNull(caixa.get("data_fechamento"));
		assertEquals(80.0, numero(caixa, "valor_fechamento"), 0.001);
	}

	@Test
	public void fecharCaixaComSenhaErradaMantemOCaixaAberto() {
		long codigo = caixaService.cadastro(caixa(CaixaTipo.CAIXA, 80.0, ""));
		sincroniza();

		String mensagem = caixaService.fechaCaixa(codigo, "senhaErrada");
		sincroniza();

		assertEquals("Senha incorreta, favor verifique", mensagem);
		Map<String, Object> caixa = linhaDoCaixa(codigo);
		assertNull(caixa.get("data_fechamento"));
		assertNull(caixa.get("valor_fechamento"));
	}

	@Test
	public void fecharCaixaJaFechadoNaoMudaOFechamento() {
		long codigo = caixaService.cadastro(caixa(CaixaTipo.CAIXA, 80.0, ""));
		sincroniza();
		caixaService.fechaCaixa(codigo, SENHA_DO_USUARIO);
		sincroniza();
		Object fechamento = linhaDoCaixa(codigo).get("data_fechamento");

		try {
			caixaService.fechaCaixa(codigo, SENHA_DO_USUARIO);
			fail("Era esperado recusar o fechamento de um caixa já fechado");
		} catch (IllegalStateException e) {
			assertEquals("Caixa já esta fechado", e.getMessage());
		}
		sincroniza();

		assertEquals(fechamento, linhaDoCaixa(codigo).get("data_fechamento"));
	}

	@Test
	public void depoisDeFecharUmCaixaEPossivelAbrirOutro() {
		long primeiro = caixaService.cadastro(caixa(CaixaTipo.CAIXA, 0.0, ""));
		sincroniza();
		caixaService.fechaCaixa(primeiro, SENHA_DO_USUARIO);
		sincroniza();

		long segundo = caixaService.cadastro(caixa(CaixaTipo.CAIXA, 0.0, ""));
		sincroniza();

		assertNull(linhaDoCaixa(segundo).get("data_fechamento"));
	}

	private static Caixa caixa(CaixaTipo tipo, Double valorAbertura, String descricao) {
		Caixa caixa = new Caixa();
		caixa.setTipo(tipo);
		caixa.setValor_abertura(valorAbertura);
		caixa.setDescricao(descricao);
		return caixa;
	}

	private CaixaLancamento lancamento(long codigoDoCaixa, TipoLancamento tipo, EstiloLancamento estilo, double valor) {
		Caixa caixa = caixaService.busca(codigoDoCaixa).orElseThrow(IllegalStateException::new);
		Usuario usuario = usuarioService.buscaUsuario(USUARIO);
		return new CaixaLancamento("", valor, tipo, estilo, caixa, usuario);
	}

	private Map<String, Object> linhaDoCaixa(long codigo) {
		return jdbc.queryForMap("select * from caixa where codigo = ?", codigo);
	}

	private int quantidadeDeLancamentos(long codigoDoCaixa) {
		return jdbc.queryForObject("select count(*) from caixa_lancamento where caixa_codigo = ?", Integer.class,
				codigoDoCaixa);
	}

	private static double numero(Map<String, Object> linha, String coluna) {
		return ((Number) linha.get(coluna)).doubleValue();
	}

	/** Envia o que o JPA tem pendente e descarta o cache, para ler o estado real do banco. */
	private void sincroniza() {
		entityManager.flush();
		entityManager.clear();
	}

	private long insere(String sql, Object... parametros) {
		KeyHolder chave = new GeneratedKeyHolder();
		jdbc.update(conexao -> {
			PreparedStatement comando = conexao.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
			for (int i = 0; i < parametros.length; i++)
				comando.setObject(i + 1, parametros[i]);
			return comando;
		}, chave);
		return chave.getKey().longValue();
	}
}

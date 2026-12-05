package net.originmobi.pdv.e2e;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.net.URL;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.openqa.selenium.Alert;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.remote.RemoteWebDriver;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;

/**
 * Teste de sistema (E2E) da abertura e do fechamento de caixa pela interface, com Selenium.
 * Mesma funcionalidade dos testes manuais do TestLink (Daniel Barros).
 */
public class CaixaAberturaFechamentoE2EIT {

	private static final String DB_URL = env("DB_URL",
			"jdbc:mysql://pdv-db/pdv?allowPublicKeyRetrieval=true&useSSL=false");
	private static final String DB_USER = env("DB_USER", "root");
	private static final String DB_PASSWORD = env("DB_PASSWORD", "123456");
	private static final String APP_URL = env("APP_BASE_URL", "http://pdv-app:8080");
	private static final String SELENIUM_URL = env("SELENIUM_REMOTE_URL", "http://selenium:4444/wd/hub");

	private WebDriver driver;
	private PaginaCaixa pagina;
	private final List<Long> caixasCriados = new ArrayList<>();
	private final List<Long> caixasJaAbertos = new ArrayList<>();

	@Before
	public void abrirNavegador() throws Exception {
		// só pode haver um caixa aberto; os que já estavam abertos são reabertos no @After
		try (Connection conexao = conecta();
				ResultSet abertos = conexao.createStatement()
						.executeQuery("select codigo from caixa where data_fechamento is null")) {
			while (abertos.next())
				caixasJaAbertos.add(abertos.getLong(1));
		}
		for (Long codigo : caixasJaAbertos)
			executa("update caixa set data_fechamento = now() where codigo = ?", codigo);

		driver = new RemoteWebDriver(new URL(SELENIUM_URL), new ChromeOptions());
		WebDriverWait wait = new WebDriverWait(driver, 20);
		driver.get(APP_URL + "/login");
		driver.findElement(By.id("user")).sendKeys("gerente");
		driver.findElement(By.id("password")).sendKeys("123");
		driver.findElement(By.id("btn-login")).click();
		wait.until(ExpectedConditions.not(ExpectedConditions.urlContains("/login")));

		pagina = new PaginaCaixa(driver, wait);
	}

	@After
	public void fecharNavegador() throws Exception {
		try {
			if (driver != null)
				driver.quit();
		} finally {
			for (Long codigo : caixasCriados) {
				executa("delete from caixa_lancamento where caixa_codigo = ?", codigo);
				executa("delete from caixa where codigo = ?", codigo);
			}
			for (Long codigo : caixasJaAbertos)
				executa("update caixa set data_fechamento = null where codigo = ?", codigo);
		}
	}

	@Test
	public void abreCaixaComValorEFechaComASenhaDoUsuario() throws Exception {
		long codigo = pagina.abrirCaixa("10000");
		caixasCriados.add(codigo);

		assertFalse(pagina.mostraFechado());
		assertEquals("Caixa fechado com sucesso", pagina.fecharCaixa("123"));
		driver.navigate().refresh();
		assertTrue(pagina.mostraFechado());

		try (Connection conexao = conecta();
				PreparedStatement consulta = conexao.prepareStatement(
						"select valor_abertura, valor_total, valor_fechamento, data_fechamento from caixa where codigo = ?")) {
			consulta.setLong(1, codigo);
			try (ResultSet caixa = consulta.executeQuery()) {
				assertTrue(caixa.next());
				assertEquals(100.0, caixa.getDouble("valor_abertura"), 0.001);
				assertEquals(100.0, caixa.getDouble("valor_total"), 0.001);
				assertEquals(100.0, caixa.getDouble("valor_fechamento"), 0.001);
				assertNotNull(caixa.getDate("data_fechamento"));
			}
		}
	}

	@Test
	public void fecharComSenhaErradaMantemOCaixaAberto() throws Exception {
		long codigo = pagina.abrirCaixa("5000");
		caixasCriados.add(codigo);

		assertEquals("Senha incorreta, favor verifique", pagina.fecharCaixa("senhaErrada"));

		driver.navigate().refresh();
		assertFalse(pagina.mostraFechado());
		try (Connection conexao = conecta();
				PreparedStatement consulta = conexao
						.prepareStatement("select data_fechamento from caixa where codigo = ?")) {
			consulta.setLong(1, codigo);
			try (ResultSet caixa = consulta.executeQuery()) {
				assertTrue(caixa.next());
				assertNull(caixa.getDate("data_fechamento"));
			}
		}
	}

	/** Page Object das telas de abertura (/caixa/form) e de gerenciamento (/caixa/gerenciar) do caixa. */
	private static class PaginaCaixa {

		private static final By TIPO = By.id("caixatipo");
		private static final By VALOR_ABERTURA = By.id("valorAbertura");
		private static final By BOTAO_ABRIR = By.cssSelector(".btn-abrir-caixa");
		private static final By BOTAO_FECHAR = By.id("btnfechacaixa");
		private static final By SENHA = By.id("admsenha");
		private static final By CONFIRMAR_FECHAMENTO = By.cssSelector(".btn-fechar-caixa");
		private static final By STATUS_FECHADO = By.id("statusFechado");

		private final WebDriver driver;
		private final WebDriverWait wait;

		PaginaCaixa(WebDriver driver, WebDriverWait wait) {
			this.driver = driver;
			this.wait = wait;
		}

		/** Abre um caixa do tipo CAIXA digitando o valor como o usuário (em centavos, pela máscara) e devolve o código. */
		long abrirCaixa(String valorDigitado) {
			driver.get(APP_URL + "/caixa/form");
			new Select(wait.until(ExpectedConditions.visibilityOfElementLocated(TIPO))).selectByValue("CAIXA");
			driver.findElement(VALOR_ABERTURA).sendKeys(valorDigitado);
			driver.findElement(BOTAO_ABRIR).click();
			wait.until(ExpectedConditions.urlContains("/caixa/gerenciar/"));
			String url = driver.getCurrentUrl();
			return Long.parseLong(url.substring(url.lastIndexOf('/') + 1));
		}

		/** Fecha o caixa aberto na tela pelo modal de senha e devolve o texto do alerta. */
		String fecharCaixa(String senha) {
			wait.until(ExpectedConditions.elementToBeClickable(BOTAO_FECHAR)).click();
			wait.until(ExpectedConditions.visibilityOfElementLocated(SENHA)).sendKeys(senha);
			driver.findElement(CONFIRMAR_FECHAMENTO).click();
			Alert alerta = wait.until(ExpectedConditions.alertIsPresent());
			String texto = alerta.getText();
			alerta.accept();
			return texto;
		}

		boolean mostraFechado() {
			return !driver.findElements(STATUS_FECHADO).isEmpty();
		}
	}

	private Connection conecta() throws Exception {
		return DriverManager.getConnection(DB_URL, DB_USER, DB_PASSWORD);
	}

	private void executa(String sql, long codigo) throws Exception {
		try (Connection conexao = conecta(); PreparedStatement comando = conexao.prepareStatement(sql)) {
			comando.setLong(1, codigo);
			comando.executeUpdate();
		}
	}

	private static String env(String nome, String padrao) {
		String valor = System.getenv(nome);
		return valor == null || valor.isEmpty() ? padrao : valor;
	}
}

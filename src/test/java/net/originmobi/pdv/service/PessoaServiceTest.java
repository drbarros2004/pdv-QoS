package net.originmobi.pdv.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Date;
import java.text.ParseException;
import java.util.Optional;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

import net.originmobi.pdv.model.Cidade;
import net.originmobi.pdv.model.Pessoa;
import net.originmobi.pdv.repository.PessoaRepository;

@RunWith(MockitoJUnitRunner.class)
public class PessoaServiceTest {

    @InjectMocks
    private PessoaService service;

    @Mock
    private PessoaRepository pessoas;

    @Mock
    private CidadeService cidades;

    @Mock
    private EnderecoService enderecos;

    @Mock
    private TelefoneService telefones;

    @Before
    public void preparar() {
        when(cidades.busca(1L)).thenReturn(Optional.of(new Cidade()));
    }

    @Test
    public void testCadastrarDataDeNascimentoValida() throws ParseException {
        String obtido = cadastrar("15/01/2000");

        assertEquals("Pessoa salva com sucesso", obtido);
        ArgumentCaptor<Pessoa> captor = ArgumentCaptor.forClass(Pessoa.class);
        verify(pessoas).save(captor.capture());
        assertEquals(Date.valueOf("2000-01-15"), captor.getValue().getData_nascimento());
    }

    @Test
    public void testCadastrarDataDeNascimentoComSufixo() throws ParseException {
        assertDataRejeitada("15/01/2000abc");
    }

    @Test
    public void testCadastrarDataDeNascimentoInexistente() throws ParseException {
        assertDataRejeitada("31/02/2000");
    }

    @Test
    public void testCadastrarDataDeNascimentoNula() throws ParseException {
        assertDataRejeitada(null);
    }

    private void assertDataRejeitada(String dataNascimento) throws ParseException {
        try {
            cadastrar(dataNascimento);
            fail("Era esperado rejeitar a data " + dataNascimento);
        } catch (RuntimeException e) {
            assertEquals("Data de nascimento inválida, informe no formato dd/mm/aaaa", e.getMessage());
        }
        verify(pessoas, never()).save(any(Pessoa.class));
    }

    private String cadastrar(String dataNascimento) throws ParseException {
        return service.cadastrar(0L, "Maria", "Maria", "12345678909", dataNascimento, "", 0L, 1L, "Rua A", "Centro",
                "10", "20000000", "", 0L, "21999999999", "CELULAR", null);
    }
}

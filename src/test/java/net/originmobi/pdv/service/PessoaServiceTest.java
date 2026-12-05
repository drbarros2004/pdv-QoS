package net.originmobi.pdv.service;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyZeroInteractions;
import static org.mockito.Mockito.when;

import java.sql.Date;
import java.util.Optional;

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

    @Test
    public void testCadastrarDataDeNascimentoValida() {
        when(cidades.busca(1L)).thenReturn(Optional.of(new Cidade()));

        String obtido = cadastrar("15/01/2000");

        String esperado = "Pessoa salva com sucesso";
        assertEquals(esperado, obtido);
        ArgumentCaptor<Pessoa> captor = ArgumentCaptor.forClass(Pessoa.class);
        verify(pessoas).save(captor.capture());
        assertEquals(Date.valueOf("2000-01-15"), captor.getValue().getData_nascimento());
    }

    @Test
    public void testCadastrarDataDeNascimentoComSufixo() {
        assertDataRejeitada("15/01/2000abc");
    }

    @Test
    public void testCadastrarDataDeNascimentoInexistente() {
        assertDataRejeitada("31/02/2000");
    }

    @Test
    public void testCadastrarDataDeNascimentoNula() {
        assertDataRejeitada(null);
    }

    private void assertDataRejeitada(String dataNascimento) {
        try {
            cadastrar(dataNascimento);
            fail("Era esperado rejeitar a data " + dataNascimento);
        } catch (IllegalArgumentException e) {
            String obtido = e.getMessage();
            String esperado = "Data de nascimento inválida, informe no formato dd/mm/aaaa";
            assertEquals(esperado, obtido);
        }
        verify(pessoas, never()).save(any(Pessoa.class));
        verifyZeroInteractions(cidades, enderecos, telefones);
    }

    private String cadastrar(String dataNascimento) {
        return service.cadastrar(0L, "Maria", "Maria", "12345678909", dataNascimento, "", 0L, 1L, "Rua A", "Centro",
                "10", "20000000", "", 0L, "21999999999", "CELULAR", null);
    }
}

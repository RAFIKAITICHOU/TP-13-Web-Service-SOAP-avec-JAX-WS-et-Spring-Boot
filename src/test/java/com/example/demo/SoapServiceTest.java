package com.example.demo;

import com.example.demo.entities.Compte;
import com.example.demo.entities.TypeCompte;
import com.example.demo.repositories.CompteRepository;
import com.example.demo.ws.CompteSoapService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SoapServiceTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private CompteSoapService compteSoapService;

    @Autowired
    private CompteRepository compteRepository;

    @BeforeEach
    void setUp() {
        compteRepository.deleteAll();
    }

    private String soapUrl() {
        return "http://localhost:" + port + "/services/ws";
    }

    private ResponseEntity<String> sendSoapRequest(String bodyXml) {
        String envelope = """
                <soapenv:Envelope xmlns:soapenv="http://schemas.xmlsoap.org/soap/envelope/"
                                  xmlns:ws="http://ws.demo.example.com/">
                   <soapenv:Header/>
                   <soapenv:Body>
                      %s
                   </soapenv:Body>
                </soapenv:Envelope>
                """.formatted(bodyXml);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.TEXT_XML);
        return restTemplate.postForEntity(soapUrl(), new HttpEntity<>(envelope, headers), String.class);
    }

    @Test
    void wsdlShouldBeAccessible() {
        ResponseEntity<String> response = restTemplate.getForEntity(soapUrl() + "?wsdl", String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody())
                .contains("BanqueWS")
                .contains("getComptes")
                .contains("getCompteById")
                .contains("createCompte")
                .contains("deleteCompte");
    }

    @Test
    void shouldExecuteCrudOperationsViaSoapEndpoints() {
        // 1. createCompte
        ResponseEntity<String> createResp = sendSoapRequest("""
                <ws:createCompte>
                   <solde>4000</solde>
                   <type>COURANT</type>
                </ws:createCompte>
                """);
        assertThat(createResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(createResp.getBody())
                .contains("<solde>4000.0</solde>")
                .contains("<type>COURANT</type>");

        List<Compte> saved = compteRepository.findAll();
        assertThat(saved).hasSize(1);
        Long createdId = saved.get(0).getId();

        // 2. getComptes
        ResponseEntity<String> listResp = sendSoapRequest("<ws:getComptes/>");
        assertThat(listResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listResp.getBody())
                .contains("<id>" + createdId + "</id>")
                .contains("<solde>4000.0</solde>")
                .contains("<type>COURANT</type>");

        // 3. getCompteById
        ResponseEntity<String> getByIdResp = sendSoapRequest("""
                <ws:getCompteById>
                   <id>%d</id>
                </ws:getCompteById>
                """.formatted(createdId));
        assertThat(getByIdResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(getByIdResp.getBody())
                .contains("<id>" + createdId + "</id>")
                .contains("<solde>4000.0</solde>");

        // 4. updateCompte
        ResponseEntity<String> updateResp = sendSoapRequest("""
                <ws:updateCompte>
                   <id>%d</id>
                   <solde>5500.5</solde>
                   <type>EPARGNE</type>
                </ws:updateCompte>
                """.formatted(createdId));
        assertThat(updateResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updateResp.getBody())
                .contains("<id>" + createdId + "</id>")
                .contains("<solde>5500.5</solde>")
                .contains("<type>EPARGNE</type>");

        // 5. deleteCompte (existing)
        ResponseEntity<String> deleteResp = sendSoapRequest("""
                <ws:deleteCompte>
                   <id>%d</id>
                </ws:deleteCompte>
                """.formatted(createdId));
        assertThat(deleteResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(deleteResp.getBody()).contains("<return>true</return>");

        // 5. deleteCompte (non-existing)
        ResponseEntity<String> deleteMissingResp = sendSoapRequest("""
                <ws:deleteCompte>
                   <id>%d</id>
                </ws:deleteCompte>
                """.formatted(createdId));
        assertThat(deleteMissingResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(deleteMissingResp.getBody()).contains("<return>false</return>");
    }

    @Test
    void shouldHandleServiceMethodsDirectly() {
        Compte created = compteSoapService.createCompte(2500.5, TypeCompte.EPARGNE);
        assertThat(created.getId()).isNotNull();
        assertThat(created.getSolde()).isEqualTo(2500.5);
        assertThat(created.getType()).isEqualTo(TypeCompte.EPARGNE);
        assertThat(created.getDateCreation()).isNotNull();

        Compte fetched = compteSoapService.getCompteById(created.getId());
        assertThat(fetched).isNotNull();
        assertThat(fetched.getSolde()).isEqualTo(2500.5);

        assertThat(compteSoapService.getComptes()).hasSize(1);
        assertThat(compteSoapService.deleteCompte(created.getId())).isTrue();
        assertThat(compteSoapService.getCompteById(created.getId())).isNull();
        assertThat(compteSoapService.deleteCompte(created.getId())).isFalse();
    }
}

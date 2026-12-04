package gov.cms.madie.madiefhirservice.services;

import static gov.cms.madie.madiefhirservice.constants.UriConstants.MadieMeasureReport.GROUP_LINK_ID_URI;
import static gov.cms.madie.madiefhirservice.constants.UriConstants.MadieMeasureReport.POPULATION_LINK_ID_URI;
import static gov.cms.madie.madiefhirservice.constants.UriConstants.MadieMeasureReport.STRATIFIER_LINK_ID_URI;
import static java.util.Collections.emptyList;
import static java.util.Collections.singletonList;
import static org.hamcrest.CoreMatchers.equalTo;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import gov.cms.madie.models.dto.ExportDTO;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.time.DateFormatUtils;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Element;
import org.hl7.fhir.r4.model.MeasureReport;
import org.hl7.fhir.r4.model.Parameters;
import org.hl7.fhir.r4.model.Quantity;
import org.hl7.fhir.r4.model.Reference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.parser.IParser;
import ca.uhn.fhir.parser.StrictErrorHandler;
import gov.cms.madie.madiefhirservice.constants.UriConstants;
import gov.cms.madie.madiefhirservice.exceptions.InternalServerException;
import gov.cms.madie.madiefhirservice.exceptions.ResourceNotFoundException;
import gov.cms.madie.madiefhirservice.utils.FhirResourceHelpers;
import gov.cms.madie.madiefhirservice.utils.MeasureTestHelper;
import gov.cms.madie.madiefhirservice.utils.ResourceFileUtil;
import gov.cms.madie.models.common.BundleType;
import gov.cms.madie.models.measure.Group;
import gov.cms.madie.models.measure.Measure;
import gov.cms.madie.models.measure.MeasureObservation;
import gov.cms.madie.models.measure.PopulationType;
import gov.cms.madie.models.measure.Stratification;
import gov.cms.madie.models.measure.TestCase;
import gov.cms.madie.models.measure.CompositeScoreExpectedValue;
import gov.cms.madie.models.measure.Score;
import gov.cms.madie.models.measure.TestCaseGroupPopulation;
import gov.cms.madie.models.measure.TestCasePopulationValue;
import gov.cms.madie.packaging.utils.PackagingUtilityFactory;
import gov.cms.madie.packaging.utils.qicore411.PackagingUtilityImpl;

@ExtendWith(MockitoExtension.class)
class TestCaseBundleServiceTest implements ResourceFileUtil {

  @InjectMocks private TestCaseBundleService testCaseBundleService;

  @Spy private FhirContext fhirContext;

  @Spy private FhirResourceHelpers fhirResourceHelpers;

  private Measure madieMeasure;

  private TestCase testCase;

  private ExportDTO exportDTO;
  private IParser parser;
  private static MockedStatic<PackagingUtilityFactory> factory;

  @BeforeAll
  public static void staticSetup() {
    factory = Mockito.mockStatic(PackagingUtilityFactory.class);
  }

  @AfterAll
  public static void close() {
    factory.close();
  }

  @BeforeEach
  public void setUp() {
    parser =
        fhirContext
            .newJsonParser()
            .setParserErrorHandler(new StrictErrorHandler())
            .setPrettyPrint(true);
    String madieMeasureJson = getStringFromTestResource("/measures/madie_measure.json");
    madieMeasure = MeasureTestHelper.createMadieMeasureFromJson(madieMeasureJson);
    testCase = Objects.requireNonNull(madieMeasure).getTestCases().get(0);
    exportDTO = ExportDTO.builder().bundleType(BundleType.TRANSACTION).build();
    ReflectionTestUtils.setField(fhirResourceHelpers, "madieUrl", "madie.cms.gov");
  }

  @Test
  void updateEntryForTransactionBundleType() {
    Bundle testBundle =
        parser.parseResource(Bundle.class, madieMeasure.getTestCases().get(0).getJson());
    Bundle.BundleEntryComponent patientEntry = testBundle.getEntry().get(0);
    Bundle.BundleEntryComponent encounterEntry = testBundle.getEntry().get(1);
    assertEquals(Bundle.BundleType.COLLECTION, testBundle.getType());
    assertEquals("Patient-1", patientEntry.getResource().getIdPart());
    assertEquals("Encounter-1", encounterEntry.getResource().getIdPart());
    assertNull(patientEntry.getRequest().getMethod());

    var updatedBundle =
        testCaseBundleService.updateEntry(testBundle, BundleType.TRANSACTION, parser, "123");

    Bundle.BundleEntryComponent updatedPatientEntry = updatedBundle.getEntry().get(0);
    Bundle.BundleEntryComponent updatedEncounterEntry = updatedBundle.getEntry().get(1);
    assertEquals(Bundle.BundleType.TRANSACTION, updatedBundle.getType());
    assertNotNull(updatedPatientEntry.getResource().getIdPart());
    assertNotEquals("Patient-1", updatedPatientEntry.getResource().getIdPart());
    assertNotNull(updatedEncounterEntry.getResource().getIdPart());
    assertEquals("Encounter-1", encounterEntry.getResource().getIdPart());
    assertEquals(updatedPatientEntry.getRequest().getMethod(), Bundle.HTTPVerb.PUT);
    assertEquals(
        "Patient/" + updatedPatientEntry.getResource().getId(),
        updatedEncounterEntry
            .getResource()
            .getChildByName("subject")
            .getValues()
            .get(0)
            .getChildByName("reference")
            .getValues()
            .get(0)
            .toString());
  }

  @Test
  void updateEntryForCollectionBundleType() {
    Bundle testBundle =
        parser.parseResource(Bundle.class, madieMeasure.getTestCases().get(1).getJson());
    Bundle.BundleEntryComponent patientEntry = testBundle.getEntry().get(0);
    Bundle.BundleEntryComponent encounterEntry = testBundle.getEntry().get(1);
    assertEquals(Bundle.BundleType.TRANSACTION, testBundle.getType());
    assertEquals("Patient-1", patientEntry.getResource().getIdPart());
    assertEquals("Encounter-1", encounterEntry.getResource().getIdPart());
    assertNull(testBundle.getEntry().get(0).getRequest().getMethod());

    var updatedBundle =
        testCaseBundleService.updateEntry(testBundle, BundleType.COLLECTION, parser, "123");

    Bundle.BundleEntryComponent updatedPatientEntry = updatedBundle.getEntry().get(0);
    Bundle.BundleEntryComponent updatedEncounterEntry = updatedBundle.getEntry().get(1);
    assertEquals(Bundle.BundleType.COLLECTION, updatedBundle.getType());
    assertNotNull(updatedPatientEntry.getResource().getIdPart());
    assertNotEquals("Patient-1", updatedPatientEntry.getResource().getIdPart());
    assertNotNull(updatedEncounterEntry.getResource().getIdPart());
    assertEquals("Encounter-1", encounterEntry.getResource().getIdPart());
    assertNull(updatedPatientEntry.getRequest().getMethod());
    assertNull(updatedEncounterEntry.getRequest().getMethod());
    assertEquals(
        "Patient/" + updatedPatientEntry.getResource().getId(),
        updatedEncounterEntry
            .getResource()
            .getChildByName("subject")
            .getValues()
            .get(0)
            .getChildByName("reference")
            .getValues()
            .get(0)
            .toString());
  }

  @Test
  void zipTestCaseContentsTest() throws IOException {

    PackagingUtilityImpl utility = Mockito.mock(PackagingUtilityImpl.class);

    factory.when(() -> PackagingUtilityFactory.getInstance("QI-Core v4.1.1")).thenReturn(utility);
    doReturn("This is a test".getBytes()).when(utility).getZipBundle(any(), isNull());
    IParser parser =
        fhirContext
            .newJsonParser()
            .setParserErrorHandler(new StrictErrorHandler())
            .setPrettyPrint(true);

    Bundle bundle = parser.parseResource(Bundle.class, testCase.getJson());
    Map<String, Bundle> exportableTestCaseBundle = new HashMap<>();
    exportableTestCaseBundle.put("Test", bundle);
    List<TestCase> testCaseList = new ArrayList<>();
    testCaseList.add(testCase);
    byte[] results =
        testCaseBundleService.zipTestCaseContents(
            madieMeasure, exportableTestCaseBundle, testCaseList, null);
    assertNotNull(results);
    Map<String, String> zipContents = getZipContents(results);
    assertEquals(2, zipContents.size());
    assertTrue(zipContents.containsKey("README.txt"));
    assertTrue(zipContents.containsKey(".madie"));
  }

  @Test
  void getTestCaseExportBundleMulti() {
    exportDTO = ExportDTO.builder().bundleType(BundleType.COLLECTION).build();
    Map<String, Bundle> exportMap =
        testCaseBundleService.getTestCaseExportBundle(
            madieMeasure, madieMeasure.getTestCases(), exportDTO);
    assertEquals(2, exportMap.size());

    // first test case bundle(collection)
    Bundle bundle =
        exportMap.get(
            "285d114d-9c36-4d66-b0a0-06f395bbf23d/title-v1.2.003-testcaseseries-testcasetitle");
    String patientResourceId = bundle.getEntry().get(0).getResource().getId();
    assertEquals(5, bundle.getEntry().size());
    assertEquals(bundle.getType(), Bundle.BundleType.COLLECTION);
    Bundle.BundleEntryComponent bundleEntry = bundle.getEntry().get(4);
    assertNull(bundleEntry.getRequest().getMethod());
    assertNull(bundleEntry.getRequest().getUrl());
    MeasureReport measureReport = (MeasureReport) bundleEntry.getResource();
    assertEquals(
        "madie.cms.gov/MeasureReport/" + measureReport.getIdPart(),
        bundle.getEntry().get(4).getFullUrl());
    assertEquals("MeasureReport", measureReport.getResourceType().toString());
    assertEquals(
        UriConstants.CqfTestCases.CQFM_TEST_CASES,
        measureReport.getMeta().getProfile().get(0).asStringValue());

    Parameters parameters = (Parameters) measureReport.getContained().get(0);
    assertEquals(patientResourceId, parameters.getParameter().get(0).getValue().toString());

    // Reference to parameter created above
    Reference reference = (Reference) measureReport.getExtension().get(0).getValue();
    assertEquals("#" + parameters.getId(), reference.getReference());
    assertEquals(MeasureReport.MeasureReportStatus.COMPLETE, measureReport.getStatus());
    assertEquals(MeasureReport.MeasureReportType.INDIVIDUAL, measureReport.getType());
    assertEquals("madie.cms.gov/Measure/SimpleFhirMeasureLib", measureReport.getMeasure());

    assertEquals(
        "01/01/2023", DateFormatUtils.format(measureReport.getPeriod().getStart(), "MM/dd/yyyy"));
    assertThat(
        DateFormatUtils.format(measureReport.getPeriod().getEnd(), "MM/dd/yyyy"),
        is(equalTo("12/31/2023")));
    // Groups
    assertEquals(1, measureReport.getGroup().size());
    assertEquals(6, measureReport.getGroup().get(0).getPopulation().size());
    measureReport.getGroup().get(0).getPopulation().stream()
        .filter(
            p -> "initial-population".equalsIgnoreCase(p.getCode().getCoding().get(0).getCode()))
        .findFirst()
        .ifPresent(e -> assertEquals(0, e.getCount()));
    assertEquals(1, measureReport.getGroup().size());
    assertEquals("Group_1", measureReport.getGroup().get(0).getId());
    var reportGroup = measureReport.getGroupFirstRep();
    var expectedGroup = testCase.getGroupPopulations().get(0);
    assertEquals(
        madieMeasure.getGroups().get(0).getId(), getLinkId(reportGroup, GROUP_LINK_ID_URI));
    assertEquals(6, measureReport.getGroup().get(0).getPopulation().size());
    assertEquals(
        "InitialPopulation_1_1", measureReport.getGroup().get(0).getPopulation().get(0).getId());
    assertEquals(
        "InitialPopulation_1_2", measureReport.getGroup().get(0).getPopulation().get(1).getId());
    assertEquals("Denominator_1", measureReport.getGroup().get(0).getPopulation().get(2).getId());
    assertEquals(
        "DenominatorExclusion_1", measureReport.getGroup().get(0).getPopulation().get(3).getId());
    assertEquals("Numerator_1", measureReport.getGroup().get(0).getPopulation().get(4).getId());
    assertEquals(
        "NumeratorExclusion_1", measureReport.getGroup().get(0).getPopulation().get(5).getId());
    assertEquals(2, measureReport.getGroup().get(0).getStratifier().size());
    assertEquals(
        "Stratification_1_1", measureReport.getGroup().get(0).getStratifier().get(0).getId());
    assertEquals(
        "Stratification_1_2", measureReport.getGroup().get(0).getStratifier().get(1).getId());
    for (int populationIndex = 0; populationIndex < 6; populationIndex++) {
      assertEquals(
          expectedGroup.getPopulationValues().get(populationIndex).getId(),
          getLinkId(reportGroup.getPopulation().get(populationIndex), POPULATION_LINK_ID_URI));
    }
    for (int stratifierIndex = 0; stratifierIndex < 2; stratifierIndex++) {
      assertEquals(
          expectedGroup.getStratificationValues().get(stratifierIndex).getId(),
          getLinkId(reportGroup.getStratifier().get(stratifierIndex), STRATIFIER_LINK_ID_URI));
    }

    // evaluated resources
    assertEquals(4, measureReport.getEvaluatedResource().size());
    assertEquals(
        "Patient/" + patientResourceId, measureReport.getEvaluatedResource().get(0).getReference());
    assertEquals(
        "Encounter/" + bundle.getEntry().get(1).getResource().getId(),
        measureReport.getEvaluatedResource().get(1).getReference());

    // second test case bundle(transactional)
    bundle =
        exportMap.get(
            "0ec1197a-4895-43ed-b2eb-27971f8fb95b/title-v1.2.003-testcaseseries-testcasetitle1");
    assertEquals(5, bundle.getEntry().size());
    assertEquals(bundle.getType(), Bundle.BundleType.COLLECTION);
    bundleEntry = bundle.getEntry().get(4);
    assertNull(bundleEntry.getRequest().getMethod());
    assertNull(bundleEntry.getRequest().getUrl());
  }

  @Test
  void observationLinkIdsReferenceMeasureObservationsRatherThanGeneratedTestCaseRowIds() {
    Group group = madieMeasure.getGroups().get(0);
    String criteriaReference = group.getPopulations().get(0).getId();
    group.setMeasureObservations(
        List.of(
            MeasureObservation.builder()
                .id("observation-link")
                .displayId("MeasureObservation_1")
                .criteriaReference(criteriaReference)
                .build()));
    testCase
        .getGroupPopulations()
        .get(0)
        .setPopulationValues(
            List.of("generated-row-1", "generated-row-2").stream()
                .map(
                    rowId ->
                        TestCasePopulationValue.builder()
                            .id(rowId)
                            .name(PopulationType.MEASURE_POPULATION_OBSERVATION)
                            .criteriaReference(criteriaReference)
                            .expected(1)
                            .build())
                .toList());

    for (String populationBasis : List.of("boolean", "Encounter")) {
      group.setPopulationBasis(populationBasis);
      var exports =
          testCaseBundleService.getTestCaseExportBundle(madieMeasure, List.of(testCase), exportDTO);
      MeasureReport report =
          (MeasureReport) exports.values().iterator().next().getEntry().get(4).getResource();
      assertEquals(2, report.getGroupFirstRep().getPopulation().size());
      for (var population : report.getGroupFirstRep().getPopulation()) {
        assertEquals("observation-link", getLinkId(population, POPULATION_LINK_ID_URI));
      }
    }
  }

  @Test
  void compositePopulationLinkIdsReferenceMeasurePopulations() {
    Group group = madieMeasure.getGroups().get(0);
    testCase.getGroupPopulations().get(0).setPopulationValues(null);
    testCase
        .getGroupPopulations()
        .get(0)
        .setCompositeScoreValues(
            CompositeScoreExpectedValue.builder()
                .compositeScore(Score.builder().expected(50).build())
                .denominatorScore(Score.builder().expected(2).build())
                .numeratorScore(Score.builder().expected(1).build())
                .build());

    var exports =
        testCaseBundleService.getTestCaseExportBundle(madieMeasure, List.of(testCase), exportDTO);
    MeasureReport report =
        (MeasureReport) exports.values().iterator().next().getEntry().get(4).getResource();

    assertEquals(
        List.of(group.getPopulations().get(2).getId(), group.getPopulations().get(4).getId()),
        report.getGroupFirstRep().getPopulation().stream()
            .map(population -> getLinkId(population, POPULATION_LINK_ID_URI))
            .toList());
  }

  private String getLinkId(Element element, String url) {
    return element.getExtensionByUrl(url).getValue().primitiveValue();
  }

  @Test
  void getTestCaseExportBundleMultiReducedResult() {
    madieMeasure.getTestCases().get(1).setJson("malformed");
    Map<String, Bundle> exportMap =
        testCaseBundleService.getTestCaseExportBundle(
            madieMeasure, madieMeasure.getTestCases(), exportDTO);
    // The service should remove the malformed testCase and return only the valid one
    assertEquals(1, exportMap.size());

    Bundle bundle =
        exportMap.get(
            "285d114d-9c36-4d66-b0a0-06f395bbf23d/title-v1.2.003-testcaseseries-testcasetitle");
    String patientResourceId = bundle.getEntry().get(0).getResource().getId();
    assertEquals(5, bundle.getEntry().size());
    MeasureReport measureReport = (MeasureReport) bundle.getEntry().get(4).getResource();
    assertEquals("MeasureReport", measureReport.getResourceType().toString());
    assertEquals(
        UriConstants.CqfTestCases.CQFM_TEST_CASES,
        measureReport.getMeta().getProfile().get(0).asStringValue());

    Parameters parameters = (Parameters) measureReport.getContained().get(0);
    assertEquals(patientResourceId, parameters.getParameter().get(0).getValue().toString());

    // Reference to parameter created above
    Reference reference = (Reference) measureReport.getExtension().get(0).getValue();
    assertEquals("#" + parameters.getId(), reference.getReference());
    assertEquals(MeasureReport.MeasureReportStatus.COMPLETE, measureReport.getStatus());
    assertEquals(MeasureReport.MeasureReportType.INDIVIDUAL, measureReport.getType());
    assertEquals("madie.cms.gov/Measure/SimpleFhirMeasureLib", measureReport.getMeasure());

    assertEquals(
        "01/01/2023", DateFormatUtils.format(measureReport.getPeriod().getStart(), "MM/dd/yyyy"));
    assertThat(
        DateFormatUtils.format(measureReport.getPeriod().getEnd(), "MM/dd/yyyy"),
        is(equalTo("12/31/2023")));
    // Groups
    assertEquals(1, measureReport.getGroup().size());
    assertEquals(6, measureReport.getGroup().get(0).getPopulation().size());
    measureReport.getGroup().get(0).getPopulation().stream()
        .filter(
            p -> "initial-population".equalsIgnoreCase(p.getCode().getCoding().get(0).getCode()))
        .findFirst()
        .ifPresent(e -> assertEquals(0, e.getCount()));
    assertEquals(1, measureReport.getGroup().size());
    assertEquals("Group_1", measureReport.getGroup().get(0).getId());
    assertEquals(6, measureReport.getGroup().get(0).getPopulation().size());
    assertEquals(
        "InitialPopulation_1_1", measureReport.getGroup().get(0).getPopulation().get(0).getId());
    assertEquals(
        "InitialPopulation_1_2", measureReport.getGroup().get(0).getPopulation().get(1).getId());
    assertEquals("Denominator_1", measureReport.getGroup().get(0).getPopulation().get(2).getId());
    assertEquals(
        "DenominatorExclusion_1", measureReport.getGroup().get(0).getPopulation().get(3).getId());
    assertEquals("Numerator_1", measureReport.getGroup().get(0).getPopulation().get(4).getId());
    assertEquals(
        "NumeratorExclusion_1", measureReport.getGroup().get(0).getPopulation().get(5).getId());
    assertEquals(2, measureReport.getGroup().get(0).getStratifier().size());
    assertEquals(
        "Stratification_1_1", measureReport.getGroup().get(0).getStratifier().get(0).getId());
    assertEquals(
        "Stratification_1_2", measureReport.getGroup().get(0).getStratifier().get(1).getId());

    // evaluated resources
    assertEquals(4, measureReport.getEvaluatedResource().size());
    assertEquals(
        "Patient/" + patientResourceId, measureReport.getEvaluatedResource().get(0).getReference());
    assertEquals(
        "Encounter/" + bundle.getEntry().get(1).getResource().getId(),
        measureReport.getEvaluatedResource().get(1).getReference());
  }

  @Test
  void getTestCaseExportAllThrowExceptionWhenTestCaseIsNotFound() {
    assertThrows(
        InternalServerException.class,
        () -> testCaseBundleService.getTestCaseExportBundle(madieMeasure, null, exportDTO));
  }

  @Test
  void getTestCaseExportAllThrowExceptionWhenTestCaseListIsEmpty() {
    assertThrows(
        InternalServerException.class,
        () -> testCaseBundleService.getTestCaseExportBundle(madieMeasure, emptyList(), exportDTO));
  }

  @Test
  void getTestCaseExportAllThrowExceptionWhenMeasureIsNotFound() {
    madieMeasure = null;
    assertThrows(
        InternalServerException.class,
        () ->
            testCaseBundleService.getTestCaseExportBundle(
                madieMeasure, singletonList(testCase), exportDTO));
  }

  @Test
  void getTestCaseExportAllThrowExceptionWhenTestCaseJsonIsNull() {
    testCase.setJson(null);
    assertThrows(
        ResourceNotFoundException.class,
        () ->
            testCaseBundleService.getTestCaseExportBundle(
                madieMeasure, singletonList(testCase), exportDTO));
  }

  @Test
  void getTestCaseExportAllThrowExceptionWhenTestCaseJsonIsEmpty() {
    testCase.setJson("");
    assertThrows(
        ResourceNotFoundException.class,
        () ->
            testCaseBundleService.getTestCaseExportBundle(
                madieMeasure, singletonList(testCase), exportDTO));
  }

  @Test
  void getTestCaseExportAllThrowExceptionWhenTestCaseJsonHasErrors() {
    testCase.setValidResource(false);
    assertThrows(
        ResourceNotFoundException.class,
        () ->
            testCaseBundleService.getTestCaseExportBundle(
                madieMeasure, singletonList(testCase), exportDTO));
  }

  @Test
  void getTestCaseExportAllThrowExceptionWhenAllTestCaseJsonIsMalformed() {
    testCase.setJson("test");
    assertThrows(
        ResourceNotFoundException.class,
        () ->
            testCaseBundleService.getTestCaseExportBundle(
                madieMeasure, singletonList(testCase), exportDTO));
  }

  @Test
  void getTestCaseExportBundleReturnsMeasureReportWithNoGroupPopulations() {

    madieMeasure.getTestCases().get(0).setGroupPopulations(null);
    Map<String, Bundle> exportMap =
        testCaseBundleService.getTestCaseExportBundle(
            madieMeasure, madieMeasure.getTestCases(), exportDTO);
    assertEquals(2, exportMap.size());

    Bundle bundle =
        exportMap.get(
            "285d114d-9c36-4d66-b0a0-06f395bbf23d/title-v1.2.003-testcaseseries-testcasetitle");
    MeasureReport measureReport = (MeasureReport) bundle.getEntry().get(4).getResource();
    assertEquals(0, measureReport.getGroup().size());
  }

  @Test
  void exportIncludesCountsForMissingPopulationAndStratifierExpectedValues() {
    TestCaseGroupPopulation groupPopulation = testCase.getGroupPopulations().get(0);
    List<TestCasePopulationValue> values = groupPopulation.getPopulationValues();
    values.get(0).setExpected(null);
    values.get(1).setExpected(" ");
    values.get(2).setExpected(-1);
    values.get(3).setExpected(true);
    values.get(4).setExpected(false);
    values.get(5).setExpected("3");
    groupPopulation.getStratificationValues().get(0).setPopulationValues(values);

    for (String basis : List.of("boolean", "Encounter")) {
      groupPopulation.setPopulationBasis(basis);
      Map<String, Bundle> exportMap =
          testCaseBundleService.getTestCaseExportBundle(
              madieMeasure, singletonList(testCase), exportDTO);
      Bundle bundle = exportMap.values().iterator().next();
      MeasureReport report = (MeasureReport) bundle.getEntry().get(4).getResource();
      MeasureReport parsed =
          parser.parseResource(MeasureReport.class, parser.encodeResourceToString(report));
      var group = parsed.getGroup().get(0);

      int[] expectedCounts = {0, 0, 0, 1, 0, 3};
      for (int i = 0; i < expectedCounts.length; i++) {
        assertTrue(group.getPopulation().get(i).hasCount());
        assertEquals(expectedCounts[i], group.getPopulation().get(i).getCount());
      }

      var strata = group.getStratifier().get(0).getStratum();
      assertEquals("boolean".equals(basis) ? 2 : 1, strata.size());
      for (int s = 0; s < strata.size(); s++) {
        int[] stratumCounts = s == 0 ? expectedCounts : new int[] {0, 0, 0, 0, 1, 0};
        for (int i = 0; i < stratumCounts.length; i++) {
          assertTrue(strata.get(s).getPopulation().get(i).hasCount());
          assertEquals(stratumCounts[i], strata.get(s).getPopulation().get(i).getCount());
        }
      }
    }
  }

  @Test
  void zipTestCaseContents() throws IOException {

    Map<String, Bundle> testCaseBundleMap = new HashMap<>();
    testCaseBundleMap.put(
        "test1",
        FhirContext.forR4()
            .newJsonParser()
            .parseResource(Bundle.class, madieMeasure.getTestCases().get(0).getJson()));
    testCaseBundleMap.put(
        "test2",
        FhirContext.forR4()
            .newJsonParser()
            .parseResource(Bundle.class, madieMeasure.getTestCases().get(1).getJson()));

    factory
        .when(() -> PackagingUtilityFactory.getInstance(anyString()))
        .thenReturn(new PackagingUtilityImpl());
    byte[] result =
        testCaseBundleService.zipTestCaseContents(
            madieMeasure, testCaseBundleMap, madieMeasure.getTestCases(), null);

    Map<String, String> zipContents = getZipContents(result);
    assertEquals(4, zipContents.size());
    assertTrue(zipContents.containsKey("test1.json"));
    assertTrue(zipContents.containsKey("test2.json"));
    assertTrue(zipContents.containsKey(".madie"));

    assertTrue(zipContents.containsKey("README.txt"));
    assertTrue(
        zipContents
            .get("README.txt")
            .contains(
                "Case # 1 - " + madieMeasure.getTestCases().get(0).getPatientId().toString()));
    assertTrue(
        zipContents
            .get("README.txt")
            .contains(
                "Case # 2 - " + madieMeasure.getTestCases().get(1).getPatientId().toString()));
  }

  @Test
  void zipTestCaseContentsWithExcludedTestCases() throws IOException {
    Map<String, Bundle> testCaseBundleMap = new HashMap<>();
    testCaseBundleMap.put(
        "test1",
        FhirContext.forR4()
            .newJsonParser()
            .parseResource(Bundle.class, madieMeasure.getTestCases().get(0).getJson()));
    testCaseBundleMap.put(
        "test2",
        FhirContext.forR4()
            .newJsonParser()
            .parseResource(Bundle.class, madieMeasure.getTestCases().get(1).getJson()));
    TestCase excluded1 =
        TestCase.builder()
            .id("ExcludedId1")
            .caseNumber(3)
            .patientId(UUID.randomUUID())
            .series("DENOMPass")
            .title("MultEncNoRiskAssmt")
            .build();
    TestCase excluded2 =
        TestCase.builder()
            .id("ExcludedId2")
            .caseNumber(4)
            .patientId(UUID.randomUUID())
            .series("IPPass")
            .title("MDDDxInOPEnc")
            .build();
    List<TestCase> excludedTestCases = List.of(excluded1, excluded2);

    factory
        .when(() -> PackagingUtilityFactory.getInstance(anyString()))
        .thenReturn(new PackagingUtilityImpl());
    byte[] result =
        testCaseBundleService.zipTestCaseContents(
            madieMeasure, testCaseBundleMap, madieMeasure.getTestCases(), excludedTestCases);

    Map<String, String> zipContents = getZipContents(result);
    assertEquals(4, zipContents.size());
    assertTrue(zipContents.containsKey("test1.json"));
    assertTrue(zipContents.containsKey("test2.json"));
    assertTrue(zipContents.containsKey(".madie"));
    assertTrue(zipContents.containsKey("README.txt"));
    final String errorSection =
        zipContents.get("README.txt")
            .split("The following test cases are invalid and not included in this export:")[1];
    assertTrue(errorSection.contains("Case # 3 - " + excluded1.getPatientId().toString()));
    assertTrue(errorSection.contains("Case # 4 - " + excluded2.getPatientId().toString()));
  }

  private Map<String, String> getZipContents(byte[] inputBytes) throws IOException {
    Map<String, String> zipContents = new HashMap<>();
    try (var zipInputStream = new ZipInputStream(new ByteArrayInputStream(inputBytes))) {
      ZipEntry entry;
      byte[] buffer = new byte[2048];

      while ((entry = zipInputStream.getNextEntry()) != null) {
        int size;
        String filename = FilenameUtils.getName(entry.getName());
        var byteArrayOutputStream = new ByteArrayOutputStream();
        while ((size = zipInputStream.read(buffer)) > 0) {
          byteArrayOutputStream.write(buffer, 0, size);
        }

        String fileContents = byteArrayOutputStream.toString();
        byteArrayOutputStream.flush();
        zipInputStream.closeEntry();
        zipContents.put(filename, fileContents);
      }

      zipInputStream.closeEntry();
    }
    return zipContents;
  }

  @Test
  void testGetGroupStratificationDisplayIdNoStratifications() {
    Group group1 = Group.builder().id("1").build();
    String stratDisplayId =
        testCaseBundleService.getGroupStratificationDisplayId(group1, "stratId");
    assertEquals("stratId", stratDisplayId);
  }

  @Test
  void testGetGroupStratificationDisplayIdStratificationNotFound() {
    Stratification strat = Stratification.builder().id("stratId").build();
    Group group1 = Group.builder().id("1").stratifications(List.of(strat)).build();
    String stratDisplayId =
        testCaseBundleService.getGroupStratificationDisplayId(group1, "anotherStratId");
    assertEquals("anotherStratId", stratDisplayId);
  }

  @Test
  void testGetGroupThrowsException() {
    Group group = Group.builder().id("1").build();
    assertThrows(
        ResourceNotFoundException.class, () -> testCaseBundleService.getGroup(List.of(group), "2"));
  }

  @Test
  void testGetPopulationTypeReturnsMeasureObservationForDenominatorObservation() {
    PopulationType result =
        testCaseBundleService.getPopulationType(PopulationType.DENOMINATOR_OBSERVATION);
    assertEquals(PopulationType.MEASURE_OBSERVATION, result);
  }

  @Test
  void testGetPopulationTypeReturnsMeasureObservationForNumeratorObservation() {
    PopulationType result =
        testCaseBundleService.getPopulationType(PopulationType.NUMERATOR_OBSERVATION);
    assertEquals(PopulationType.MEASURE_OBSERVATION, result);
  }

  @Test
  void testGetPopulationTypeReturnsMeasureObservationForMeasurePopulationObservation() {
    PopulationType result =
        testCaseBundleService.getPopulationType(PopulationType.MEASURE_POPULATION_OBSERVATION);
    assertEquals(PopulationType.MEASURE_OBSERVATION, result);
  }

  @Test
  void testGetPopulationTypeReturnsSameForInitialPopulation() {
    PopulationType result =
        testCaseBundleService.getPopulationType(PopulationType.INITIAL_POPULATION);
    assertEquals(PopulationType.INITIAL_POPULATION, result);
  }

  // -------------------- Composite Test Case tests --------------------

  @Test
  void isCompositePopulationReturnsTrueWhenNoPopulationValuesAndCompositeScorePresent() {
    TestCaseGroupPopulation population =
        TestCaseGroupPopulation.builder()
            .groupId("group-1")
            .populationValues(null)
            .compositeScoreValues(
                CompositeScoreExpectedValue.builder()
                    .compositeScore(Score.builder().expected(33.33).actual(0.0).build())
                    .build())
            .build();
    assertTrue(testCaseBundleService.isCompositePopulation(population));
  }

  @Test
  void isCompositePopulationReturnsTrueWhenPopulationValuesEmptyAndCompositeScorePresent() {
    TestCaseGroupPopulation population =
        TestCaseGroupPopulation.builder()
            .groupId("group-1")
            .populationValues(new ArrayList<>())
            .compositeScoreValues(
                CompositeScoreExpectedValue.builder()
                    .compositeScore(Score.builder().expected(33.33).actual(0.0).build())
                    .build())
            .build();
    assertTrue(testCaseBundleService.isCompositePopulation(population));
  }

  @Test
  void isCompositePopulationReturnsFalseWhenPopulationValuesPresent() {
    TestCaseGroupPopulation population =
        TestCaseGroupPopulation.builder()
            .groupId("group-1")
            .populationValues(
                List.of(
                    TestCasePopulationValue.builder()
                        .name(PopulationType.INITIAL_POPULATION)
                        .expected(true)
                        .build()))
            .compositeScoreValues(
                CompositeScoreExpectedValue.builder()
                    .compositeScore(Score.builder().expected(33.33).actual(0.0).build())
                    .build())
            .build();
    assertFalse(testCaseBundleService.isCompositePopulation(population));
  }

  @Test
  void isCompositePopulationReturnsFalseWhenCompositeScoreValuesNull() {
    TestCaseGroupPopulation population =
        TestCaseGroupPopulation.builder()
            .groupId("group-1")
            .populationValues(null)
            .compositeScoreValues(null)
            .build();
    assertFalse(testCaseBundleService.isCompositePopulation(population));
  }

  @Test
  void buildCompositeMeasureReportGroupComponentBuildsScoresAndPopulations() {
    TestCaseGroupPopulation population =
        TestCaseGroupPopulation.builder()
            .groupId("group-1")
            .compositeScoreValues(
                CompositeScoreExpectedValue.builder()
                    .compositeScore(Score.builder().expected(33.33).actual(0.0).build())
                    .denominatorScore(Score.builder().expected(3.0).actual(0.0).build())
                    .numeratorScore(Score.builder().expected(1.0).actual(0.0).build())
                    .build())
            .build();

    MeasureReport.MeasureReportGroupComponent groupComponent =
        new MeasureReport.MeasureReportGroupComponent();
    groupComponent.setId("Group_1");

    MeasureReport.MeasureReportGroupComponent result =
        testCaseBundleService.buildCompositeMeasureReportGroupComponent(groupComponent, population);

    // group id is preserved
    assertEquals("Group_1", result.getId());

    // measure score is the expected composite score (percentage)
    assertEquals(0, result.getMeasureScore().getValue().compareTo(new BigDecimal("33.33")));

    assertEquals(2, result.getPopulation().size());

    // Denominator is stored as an integer count
    MeasureReport.MeasureReportGroupPopulationComponent denominator = result.getPopulation().get(0);
    assertEquals(
        PopulationType.DENOMINATOR.toCode(), denominator.getCode().getCoding().get(0).getCode());
    assertTrue(denominator.hasCount());
    assertEquals(3, denominator.getCount());
    assertFalse(
        denominator.hasExtension(UriConstants.MadieMeasureReport.COMPOSITE_NUMERATOR_SCORE));

    // Numerator is stored as a Quantity extension (never a count), even for whole numbers
    MeasureReport.MeasureReportGroupPopulationComponent numerator = result.getPopulation().get(1);
    assertEquals(
        PopulationType.NUMERATOR.toCode(), numerator.getCode().getCoding().get(0).getCode());
    assertNotNull(numerator.getCountElement());
    assertFalse(numerator.getCountElement().hasValue());
    Quantity numeratorScore = getNumeratorScoreExtension(numerator);
    assertEquals(0, numeratorScore.getValue().compareTo(new BigDecimal("1.0")));
  }

  @Test
  void buildCompositeMeasureReportGroupComponentHandlesMissingDenominatorAndNumeratorScores() {
    TestCaseGroupPopulation population =
        TestCaseGroupPopulation.builder()
            .groupId("group-1")
            .compositeScoreValues(
                CompositeScoreExpectedValue.builder()
                    .compositeScore(Score.builder().expected(50.0).actual(0.0).build())
                    .denominatorScore(null)
                    .numeratorScore(null)
                    .build())
            .build();

    MeasureReport.MeasureReportGroupComponent groupComponent =
        new MeasureReport.MeasureReportGroupComponent();
    groupComponent.setId("Group_1");

    MeasureReport.MeasureReportGroupComponent result =
        testCaseBundleService.buildCompositeMeasureReportGroupComponent(groupComponent, population);

    assertTrue(result.getPopulation().isEmpty());
    assertEquals(0, result.getMeasureScore().getValue().compareTo(new BigDecimal("50.0")));
  }

  @Test
  void buildCompositeMeasureReportGroupComponentHandlesMissingCompositeScore() {
    TestCaseGroupPopulation population =
        TestCaseGroupPopulation.builder()
            .groupId("group-1")
            .compositeScoreValues(
                CompositeScoreExpectedValue.builder()
                    .compositeScore(null)
                    .denominatorScore(Score.builder().expected(4.0).actual(0.0).build())
                    .numeratorScore(Score.builder().expected(2.0).actual(0.0).build())
                    .build())
            .build();

    MeasureReport.MeasureReportGroupComponent groupComponent =
        new MeasureReport.MeasureReportGroupComponent();
    groupComponent.setId("Group_1");

    MeasureReport.MeasureReportGroupComponent result =
        testCaseBundleService.buildCompositeMeasureReportGroupComponent(groupComponent, population);

    // no measure score when composite score is absent
    assertTrue(result.getMeasureScore().isEmpty());
    assertEquals(2, result.getPopulation().size());
    assertEquals(4, result.getPopulation().get(0).getCount());
    Quantity numeratorScore = getNumeratorScoreExtension(result.getPopulation().get(1));
    assertEquals(0, numeratorScore.getValue().compareTo(new BigDecimal("2.0")));
  }

  @Test
  void buildCompositeMeasureReportGroupComponentPreservesDecimalNumeratorAsQuantityExtension() {
    TestCaseGroupPopulation population =
        TestCaseGroupPopulation.builder()
            .groupId("group-1")
            .compositeScoreValues(
                CompositeScoreExpectedValue.builder()
                    .compositeScore(Score.builder().expected(66.66).actual(0.0).build())
                    .denominatorScore(Score.builder().expected(3.0).actual(0.0).build())
                    .numeratorScore(Score.builder().expected(1.4).actual(0.0).build())
                    .build())
            .build();

    MeasureReport.MeasureReportGroupComponent groupComponent =
        new MeasureReport.MeasureReportGroupComponent();
    groupComponent.setId("Group_1");

    MeasureReport.MeasureReportGroupComponent result =
        testCaseBundleService.buildCompositeMeasureReportGroupComponent(groupComponent, population);

    // Denominator is always an integer count
    MeasureReport.MeasureReportGroupPopulationComponent denominator = result.getPopulation().get(0);
    assertTrue(denominator.hasCount());
    assertEquals(3, denominator.getCount());

    // Decimal numerator is preserved exactly as a Quantity extension and NOT rounded into count
    MeasureReport.MeasureReportGroupPopulationComponent numerator = result.getPopulation().get(1);
    assertNotNull(numerator.getCountElement());
    assertFalse(numerator.getCountElement().hasValue());
    Quantity numeratorScore = getNumeratorScoreExtension(numerator);
    assertEquals(0, numeratorScore.getValue().compareTo(new BigDecimal("1.4")));
  }

  private Quantity getNumeratorScoreExtension(
      MeasureReport.MeasureReportGroupPopulationComponent numerator) {
    assertNotNull(numerator.getCountElement());
    assertTrue(
        numerator
            .getCountElement()
            .hasExtension(UriConstants.MadieMeasureReport.COMPOSITE_NUMERATOR_SCORE));
    return (Quantity)
        numerator
            .getCountElement()
            .getExtensionByUrl(UriConstants.MadieMeasureReport.COMPOSITE_NUMERATOR_SCORE)
            .getValue();
  }
}

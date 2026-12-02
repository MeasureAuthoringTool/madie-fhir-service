package gov.cms.madie.madiefhirservice.constants;

public final class UriConstants {
  public static final String URN_UUID_PREFIX = "urn:uuid:";
  public static final String URN_IETF_RFC_3986 = "urn:ietf:rfc:3986";
  public static final String MADIE_URL = "https://madie.cms.gov";

  public static final class FhirStructureDefinitions {
    public static final String CATEGORY_URI =
        "http://hl7.org/fhir/StructureDefinition/structuredefinition-category";

    public static final String AUTHORITATIVE_SOURCE_URI =
        "http://hl7.org/fhir/StructureDefinition/artifact-authoritativeSource";
  }

  public static final class CodeSystem {
    public static final String POPULATION_SYSTEM_URI =
        "http://terminology.hl7.org/CodeSystem/measure-population";
    public static final String SCORING_SYSTEM_URI =
        "http://terminology.hl7.org/CodeSystem/measure-scoring";
    public static final String LIBRARY_SYSTEM_TYPE_URI =
        "http://terminology.hl7.org/CodeSystem/library-type";

    public static final String CODE_SYSTEM_IDENTIFIER_TYPE_URI =
        "http://terminology.hl7.org/CodeSystem/artifact-identifier-type";
    public static final String CODE_SYSTEM_MEASURE_DATA_USAGE_URI =
        "http://terminology.hl7.org/CodeSystem/measure-data-usage";
    public static final String IMPROVEMENT_NOTATION_CODE_SYSTEM_URI =
        "http://terminology.hl7.org/CodeSystem/measure-improvement-notation";

    public static final String USAGE_CONTEXT_TYPE_SYSTEM_URI =
        "http://terminology.hl7.org/CodeSystem/usage-context-type";
    public static final String MEASURE_ELIGIBILITY_SYSTEM_URI =
        "http://cms.gov/CodeSystem/measure-eligibility";
  }

  public static final class CqfMeasures {
    public static final String GROUP_LINK_ID_URI =
        "http://hl7.org/fhir/5.0/StructureDefinition/extension-Measure.group.linkId";
    public static final String POPULATION_LINK_ID_URI =
        "http://hl7.org/fhir/5.0/StructureDefinition/extension-Measure.group.population.linkId";
    public static final String STRATIFIER_LINK_ID_URI =
        "http://hl7.org/fhir/5.0/StructureDefinition/extension-Measure.group.stratifier.linkId";
    public static final String SUPPLEMENTAL_DATA_LINK_ID_URI =
        "http://hl7.org/fhir/5.0/StructureDefinition/extension-Measure.supplementalData.linkId";
    public static final String EFFECTIVE_DATA_REQUIREMENT_URL =
        "http://hl7.org/fhir/uv/crmi/StructureDefinition/crmi-effectiveDataRequirements";
    public static final String SCORING_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-scoring";
    public static final String COMPOSITE_SCORING_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-compositeScoring";
    public static final String SCORING_UNIT_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-scoringUnit";

    public static final String SCORING_PRECISION_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-scoringPrecision";
    public static final String POPULATION_BASIS =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-populationBasis";
    public static final String CQFM_TYPE =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-type";
    public static final String PROPORTION_PROFILE_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-proportionmeasure";
    public static final String COHORT_PROFILE_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-cohortmeasure";
    public static final String CV_PROFILE_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-cvmeasure";
    public static final String RATIO_PROFILE_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-ratiomeasure";
    public static final String CRITERIA_REFERENCE_URI =
        "http://hl7.org/fhir/StructureDefinition/cqf-criteriaReference";
    public static final String AGGREGATE_METHOD_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-aggregateMethod";
    public static final String APPLIES_TO_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-appliesTo";

    public static final String CQL_MEASURE_PROFILE_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-cqlmeasure";

    public static final String ELM_MEASURE_PROFILE_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-elmmeasure";

    public static final String SHAREABLE_MEASURE_PROFILE_URI =
        "http://hl7.org/fhir/uv/crmi/StructureDefinition/crmi-shareablemeasure";

    public static final String COMPUTABLE_MEASURE_PROFILE_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-computablemeasure";

    public static final String PUBLISHABLE_MEASURE_PROFILE_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-publishablemeasure";

    public static final String EXECUTABLE_MEASURE_PROFILE_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-executablemeasure";
    public static final String COMPOSITE_MEASURE_PROFILE_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-compositemeasure";

    public static final String SUPPLEMENTAL_DATA_GUIDANCE_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-supplementalDataGuidance";

    public static final String RENDER_MISSING_ELEMENTS_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-renderMissingElements";

    public static final String LIMITATIONS_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-limitations";

    public static final String TRENDING_ISSUES_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-trendingIssues";

    public static final String REPORTING_TIMING_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-reportingTiming";

    public static final String MEASURE_DEFINITION_EXT_URI =
        // TODO Use this URL once liquid templates are updated:
        //  "http://hl7.org/fhir/5.0/StructureDefinition/extension-Measure.term";
        "http://hl7.org/fhir/StructureDefinition/cqf-definitionTerm";

    public static final String INCLUDE_IN_REPORT_TYPE_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-includeInReportType";

    public static final String DIRECT_REFERENCE_CODE_URI =
        "http://hl7.org/fhir/StructureDefinition/cqf-directReferenceCode";

    public static final String RATE_AGGREGATION_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-rateAggregation";

    public static final String IMPROVEMENT_NOTATION_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-improvementNotation";

    public static final String IMPROVEMENT_NOTATION_GUIDANCE_URI =
        "http://hl7.org/fhir/StructureDefinition/cqf-improvementNotationGuidance";
    public static final String CQFM_GROUP_ID_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-groupId";
    public static final String CQFM_COMPONENT_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-component";
    public static final String INTENDED_VENUE_CODES_URI =
        "http://hl7.org/fhir/uv/cqm/CodeSystem/intended-venue-codes";
    public static final String DATA_ABSENT_REASON_URI =
        "http://hl7.org/fhir/StructureDefinition/data-absent-reason";
  }

  public static final class CqfTestCases {
    public static final String CQFM_TEST_CASES =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-testcase";
    public static final String IS_TEST_CASE =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-isTestCase";
    public static final String CQFM_INPUT_PARAMETERS =
        "http://hl7.org/fhir/StructureDefinition/cqf-inputParameters";
    public static final String CQFM_TEST_CASE_DESCRIPTION =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-testCaseDescription";
  }

  public static final class QiCore {
    public static final String PATIENT_PROFILE_URI =
        "http://hl7.org/fhir/us/qicore/StructureDefinition/qicore-patient";
  }

  public static final class MadieMeasure {
    public static final String CMS_ID = "https://madie.cms.gov/measure/cmsId";
    public static final String SHORT_NAME = "https://madie.cms.gov/measure/shortName";
    public static final String CBE_ID = "https://madie.cms.gov/measure/cbeId";
  }

  public static final class MadieMeasureReport {
    public static final String GROUP_LINK_ID_URI =
        "http://hl7.org/fhir/5.0/StructureDefinition/extension-MeasureReport.group.linkId";
    public static final String POPULATION_LINK_ID_URI =
        "http://hl7.org/fhir/5.0/StructureDefinition/extension-MeasureReport.group.population.linkId";
    public static final String STRATIFIER_LINK_ID_URI =
        "http://hl7.org/fhir/5.0/StructureDefinition/extension-MeasureReport.group.stratifier.linkId";
    public static final String COMPOSITE_NUMERATOR_SCORE =
        "http://hl7.org/fhir/StructureDefinition/measurereport-countQuantity";
  }

  public static final class Library {
    public static String SHAREABLE_LIBRARY_URI =
        "http://hl7.org/fhir/uv/crmi/StructureDefinition/crmi-shareablelibrary";

    public static String COMPUTABLE_LIBRARY_URI =
        "http://hl7.org/fhir/uv/crmi/StructureDefinition/crmi-computablelibrary";

    public static String PUBLISHABLE_LIBRARY_URI =
        "http://hl7.org/fhir/uv/cqm/StructureDefinition/cqm-publishablelibrary";

    public static String EXECUTABLE_LIBRARY_URI =
        "http://hl7.org/fhir/uv/crmi/StructureDefinition/crmi-executablelibrary";

    public static String CQL_LIBRARY_URI =
        "http://hl7.org/fhir/uv/cql/StructureDefinition/cql-library";

    public static String ELM_JSON_LIBRARY_URI =
        "http://hl7.org/fhir/uv/cql/StructureDefinition/elm-json-library";

    public static String ELM_XML_LIBRARY_URI =
        "http://hl7.org/fhir/uv/cql/StructureDefinition/elm-xml-library";

    public static final String CQL_OPTIONS_URL =
        "http://hl7.org/fhir/StructureDefinition/cqf-cqlOptions";
  }
}

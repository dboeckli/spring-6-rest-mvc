package ch.dboeckli.spring.restmvc.service;

import ch.dboeckli.spring.restmvc.bootstrap.BeerCSVRecord;
import org.junit.jupiter.api.Test;
import org.springframework.util.ResourceUtils;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BeerCsvServiceImplTest {

    @Test
    void testConvertCSV() throws FileNotFoundException {
        File file = ResourceUtils.getFile("classpath:csvdata/beers.csv");
        BeerCsvService beerCsvService = new BeerCsvServiceImpl();

        List<BeerCSVRecord> beerCSVRecordList = beerCsvService.convertCSV(file);

        assertThat(beerCSVRecordList).hasSize(500);
    }

    @Test
    void convertCSVWrapsFileNotFoundInRuntimeException() {
        BeerCsvService beerCsvService = new BeerCsvServiceImpl();
        File missingFile = new File("does-not-exist.csv");

        assertThatThrownBy(() -> beerCsvService.convertCSV(missingFile)).isInstanceOf(RuntimeException.class)
            .hasCauseInstanceOf(FileNotFoundException.class);
    }

}

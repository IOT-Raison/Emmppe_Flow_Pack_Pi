package com.example.modbusapplication.Service;

import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import com.example.modbusapplication.Model.FileLock;
import com.example.modbusapplication.Model.RawRecordDTO;
import java.io.*;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;

@Service
public class PackingUploaderService {

    private static final String FILE_PATH = "packing-buffer.txt";
    private static final String TEMP_FILE_PATH = "temp.txt";
    private static final String UPLOAD_URL = "https://emmppe.raisondigital.com/modbus/upload-packing-bytes";
    //private static final String UPLOAD_URL = "https://localhost:8082/modbus/upload-packing-bytes";
    private static final int MAX_RETRY_ATTEMPTS = 3;
    private static final int MAX_LINES = 1;


    private final RestTemplate restTemplate = new RestTemplate();

    public void uploadData() {

        synchronized (FileLock.LOCK) {

            ensureFileExists();

            List<RawRecordDTO> rawRecordDTOs = readFileAndPrepareData();
            if (rawRecordDTOs.isEmpty()) {
                System.out.println("No data to upload.");
                return;
            }

            try {
                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);

                HttpEntity<List<RawRecordDTO>> request =
                        new HttpEntity<>(rawRecordDTOs, headers);

    ResponseEntity<String> response =
            sendDataToServer(request, 0);

    // delete line for BOTH valid & invalid
    deleteLinesInFile(rawRecordDTOs.size());

    System.out.println("Record processed. Status: " + response.getStatusCode());

            } catch (Exception e) {
                System.err.println("Upload error: " + e.getMessage());
            }
        }
    }

    // -------------------- HELPERS --------------------

    private void ensureFileExists() {
        try {
            Path path = Paths.get(FILE_PATH);
            if (!Files.exists(path)) {
                Files.createFile(path);
                System.out.println("Created missing buffer file: " + FILE_PATH);
            }
        } catch (IOException e) {
            System.err.println("Failed to create buffer file: " + e.getMessage());
        }
    }

    // private ResponseEntity<String> sendDataToServer(
    //         HttpEntity<List<RawRecordDTO>> request, int attempt) {

    //     if (attempt >= MAX_RETRY_ATTEMPTS) {
    //         System.out.println("Max retry attempts reached.");
    //         return new ResponseEntity<>(HttpStatus.INTERNAL_SERVER_ERROR);
    //     }

    //     try {
    //         return restTemplate.postForEntity(
    //                 UPLOAD_URL, request, String.class);
    //     } catch (Exception e) {
    //         System.out.println("Retry attempt " + (attempt + 1) + " failed");
    //         return sendDataToServer(request, attempt + 1);
    //     }
    // }

    private ResponseEntity<String> sendDataToServer(
        HttpEntity<List<RawRecordDTO>> request, int attempt) {

    try {
        return restTemplate.postForEntity(
                UPLOAD_URL, request, String.class);

    } catch (Exception e) {
        if (attempt >= MAX_RETRY_ATTEMPTS - 1) {
            throw e; // <-- IMPORTANT
        }
        System.out.println("Retry attempt " + (attempt + 1) + " failed");
        return sendDataToServer(request, attempt + 1);
    }
}


 private List<RawRecordDTO> readFileAndPrepareData() {

    List<RawRecordDTO> rawRecordDTOs = new ArrayList<>();

    try (BufferedReader reader = Files.newBufferedReader(Paths.get(FILE_PATH))) {
        String line;
        int count = 0;

        while ((line = reader.readLine()) != null && count < MAX_LINES) {
            if (!line.isBlank()) {
                rawRecordDTOs.add(new RawRecordDTO(line));
                count++;
            }
        }

    } catch (IOException e) {
        System.err.println("Error reading file: " + e.getMessage());
    }

    return rawRecordDTOs;
}

    private void deleteLinesInFile(int linesToDelete) throws IOException {

        Path input = Paths.get(FILE_PATH);
        Path temp = Paths.get(TEMP_FILE_PATH);

        try (BufferedReader reader = Files.newBufferedReader(input);
             BufferedWriter writer = Files.newBufferedWriter(temp)) {

            // Skip uploaded lines
            for (int i = 0; i < linesToDelete; i++) {
                reader.readLine();
            }

            String line;
            while ((line = reader.readLine()) != null) {
                writer.write(line);
                writer.newLine();
            }
        }

        Files.move(temp, input, StandardCopyOption.REPLACE_EXISTING);
    }

}

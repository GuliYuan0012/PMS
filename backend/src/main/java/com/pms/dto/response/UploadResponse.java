package com.pms.dto.response;

/** 上传结果。 */
public record UploadResponse(String url, String fileName, long size, String contentType) {
}
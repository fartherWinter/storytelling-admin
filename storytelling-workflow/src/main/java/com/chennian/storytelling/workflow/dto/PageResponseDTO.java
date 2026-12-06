package com.chennian.storytelling.workflow.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 分页响应DTO
 *
 * @author chennian
 */
@Data
@ApiModel("分页响应DTO")
public class PageResponseDTO<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    @ApiModelProperty(value = "当前页码")
    private Integer pageNum;

    @ApiModelProperty(value = "每页大小")
    private Integer pageSize;

    @ApiModelProperty(value = "总记录数")
    private Long total;

    @ApiModelProperty(value = "总页数")
    private Integer pages;

    @ApiModelProperty(value = "数据列表")
    private List<T> list;

    @ApiModelProperty(value = "是否有下一页")
    private Boolean hasNext;

    @ApiModelProperty(value = "是否有上一页")
    private Boolean hasPrevious;

    @ApiModelProperty(value = "是否为第一页")
    private Boolean isFirst;

    @ApiModelProperty(value = "是否为最后一页")
    private Boolean isLast;

    public PageResponseDTO() {
    }

    public PageResponseDTO(Integer pageNum, Integer pageSize, Long total, List<T> list) {
        this.pageNum = pageNum;
        this.pageSize = pageSize;
        this.total = total;
        this.list = list;
        this.pages = (int) Math.ceil((double) total / pageSize);
        this.hasNext = pageNum < pages;
        this.hasPrevious = pageNum > 1;
        this.isFirst = pageNum == 1;
        this.isLast = pageNum.equals(pages);
    }

    public static <T> PageResponseDTO<T> of(Integer pageNum, Integer pageSize, Long total, List<T> list) {
        return new PageResponseDTO<>(pageNum, pageSize, total, list);
    }

    public static <T> PageResponseDTO<T> empty(Integer pageNum, Integer pageSize) {
        return new PageResponseDTO<>(pageNum, pageSize, 0L, List.of());
    }

}
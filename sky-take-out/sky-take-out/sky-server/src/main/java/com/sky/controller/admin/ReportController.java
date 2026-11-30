package com.sky.controller.admin;

import com.sky.dto.GoodsSalesDTO;
import com.sky.exception.BaseException;
import com.sky.result.Result;
import com.sky.service.ReportService;
import com.sky.vo.OrderReportVO;
import com.sky.vo.SalesTop10ReportVO;
import com.sky.vo.TurnoverReportVO;
import com.sky.vo.UserReportVO;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletResponse;
import java.time.LocalDate;
import java.util.List;

/**
 * 数据统计
 **/
@RestController
@Api(tags = "数据统计接口")
@RequestMapping("/admin/report")
@Slf4j
public class ReportController {

    @Autowired
    private ReportService reportService;

    /**
     * 营业额统计
     * @param begin
     * @param end
     * @return
     */
    @GetMapping("/turnoverStatistics")
    @ApiOperation("营业额统计")
    public Result<TurnoverReportVO> turnoverStatistics(
            @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate begin,
            @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate end) {
        validateRange(begin, end);
        log.info("营业额数据统计：{}到{}", begin, end);
        return Result.success(reportService.turnoverStatistics(begin, end));
    }

    /**
     * 用户统计
     * @param begin
     * @param end
     */
    @GetMapping("/userStatistics")
    @ApiOperation("用户统计")
    public Result<UserReportVO> userStatistics(
            @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate begin,
            @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate end) {
        validateRange(begin, end);
        log.info("用户统计：{}到{}", begin, end);
        return Result.success(reportService.userStatistics(begin, end));
    }

    /**
     * 订单统计
     * @param begin
     * @param end
     */
    @GetMapping("/ordersStatistics")
    @ApiOperation("订单统计")
    public Result<OrderReportVO> ordersStatistics(
            @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate begin,
            @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate end) {
        validateRange(begin, end);
        log.info("订单统计：{}到{}", begin, end);
        return Result.success(reportService.orderStatistics(begin, end));
    }

    /**
     * 销量排名Top10
     * @param begin
     * @param end
     * @return
     */
    @GetMapping("/top10")
    @ApiOperation("销量排名Top10")
    public Result<SalesTop10ReportVO> getTop10(
            @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate begin,
            @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate end){
        validateRange(begin, end);
        log.info("查询{},{}的销量排名", begin, end);
        return Result.success(reportService.getTop10(begin, end));
    }

    /**
     * 导出统计报表
     * @param response
     * @return
     */
    @GetMapping("/export")
    @ApiOperation("导出统计报表")
    public void export(HttpServletResponse response){
        reportService.expertData(response);
    }

    /**
     * 统计区间校验：防止 begin &gt; end 造成死循环/内存溢出，同时限制最大跨度。
     */
    private void validateRange(LocalDate begin, LocalDate end) {
        if (begin == null || end == null) {
            throw new BaseException("统计开始日期和结束日期不能为空");
        }
        if (end.isBefore(begin)) {
            throw new BaseException("统计结束日期不能早于开始日期");
        }
        if (java.time.temporal.ChronoUnit.DAYS.between(begin, end) > 366) {
            throw new BaseException("统计区间不能超过 366 天");
        }
    }
}

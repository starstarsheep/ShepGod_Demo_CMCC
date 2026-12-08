package cn.edu.ljcul.live.common;

import com.baomidou.mybatisplus.core.metadata.IPage;
import lombok.Data;

import java.io.Serializable;
import java.util.List;

@Data
public class PageResult<T> implements Serializable {

    private List<T> records = List.of();
    private long total;
    private long page;
    private long size;
    private long pages;

    public static <T> PageResult<T> of(List<T> records, long total, long page, long size) {
        PageResult<T> r = new PageResult<>();
        r.setRecords(records == null ? List.of() : records);
        r.setTotal(total);
        r.setPage(page);
        r.setSize(size);
        r.setPages(size <= 0 ? 0 : (total + size - 1) / size);
        return r;
    }

    public static <T> PageResult<T> of(IPage<T> p) {
        return of(p.getRecords(), p.getTotal(), p.getCurrent(), p.getSize());
    }
}

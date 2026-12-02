package com.plainplayer.app;

import java.time.LocalDate;

final class ChristmasAdvent {
    static final class Film {
        final String title, year, imdb;
        Film(String title, String year, String imdb) { this.title=title; this.year=year; this.imdb=imdb; }
    }
    static final Film[] FILMS = {
        new Film("Elf", "2003", "tt0319343"),
        new Film("The Santa Clause", "1994", "tt0111070"),
        new Film("The Polar Express", "2004", "tt0338348"),
        new Film("Arthur Christmas", "2011", "tt1430607"),
        new Film("The Christmas Chronicles", "2018", "tt2990140"),
        new Film("Home Alone 2: Lost in New York", "1992", "tt0104431"),
        new Film("The Muppet Christmas Carol", "1992", "tt0104940"),
        new Film("How the Grinch Stole Christmas", "2000", "tt0170016"),
        new Film("Klaus", "2019", "tt4729430"),
        new Film("Jingle All the Way", "1996", "tt0116705"),
        new Film("Miracle on 34th Street", "1994", "tt0110527"),
        new Film("The Snowman", "1982", "tt0084701"),
        new Film("A Christmas Carol", "2009", "tt1067106"),
        new Film("The Santa Clause 2", "2002", "tt0304669"),
        new Film("The Grinch", "2018", "tt2709692"),
        new Film("Nativity!", "2009", "tt1242447"),
        new Film("The Christmas Chronicles 2", "2020", "tt11057644"),
        new Film("The Nightmare Before Christmas", "1993", "tt0107688"),
        new Film("A Boy Called Christmas", "2021", "tt10187208"),
        new Film("Scrooged", "1988", "tt0096061"),
        new Film("White Christmas", "1954", "tt0047673"),
        new Film("The Holiday", "2006", "tt0457939"),
        new Film("Home Alone", "1990", "tt0099785"),
        new Film("It's a Wonderful Life", "1946", "tt0038650"),
        new Film("The Bishop’s Wife", "1947", "tt0039190")
    };
    static int unlocked(LocalDate date) { return date.getMonthValue()==12 ? Math.min(25,date.getDayOfMonth()) : 0; }
    static String key(LocalDate date, int day, String profile) { return profile+":"+date.getYear()+":"+day; }
}
